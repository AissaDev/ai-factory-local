package com.aifactory.infrastructure.storage;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Component
public class DatasetFileStorage {

    private static final long MAX_FILE_SIZE_BYTES = 50L * 1024 * 1024;

    private static final Map<String, String> SUPPORTED_EXTENSIONS = Map.of(
            ".csv", "text/csv",
            ".json", "application/json",
            ".jsonl", "application/x-ndjson",
            ".txt", "text/plain",
            ".md", "text/markdown",
            ".pdf", "application/pdf"
    );

    private final Path root;

    public DatasetFileStorage(
            @Value("${aifactory.storage.datasets-path:./data/datasets}") String storagePath
    ) {
        this.root = Path.of(storagePath).toAbsolutePath().normalize();
    }

    public StoredDatasetFile store(UUID projectId, UUID versionId, MultipartFile file) {
        validateFile(file);

        String originalFileName = safeFileName(file.getOriginalFilename());
        String extension = extensionOf(originalFileName);
        String storageKey = projectId + "/" + versionId + extension;

        Path target = resolveStorageKey(storageKey);
        try {
            Files.createDirectories(target.getParent());
            MessageDigest digest = MessageDigest.getInstance("SHA-256");

            try (
                    InputStream input = new DigestInputStream(file.getInputStream(), digest);
                    OutputStream output = Files.newOutputStream(
                            target,
                            StandardOpenOption.CREATE_NEW,
                            StandardOpenOption.WRITE
                    )
            ) {
                input.transferTo(output);
            }

            long storedSize = Files.size(target);
            if (storedSize != file.getSize()) {
                Files.deleteIfExists(target);
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "La taille du fichier importé ne correspond pas à la taille reçue."
                );
            }

            String contentType = SUPPORTED_EXTENSIONS.get(extension);

            return new StoredDatasetFile(
                    originalFileName,
                    contentType,
                    storedSize,
                    HexFormat.of().formatHex(digest.digest()),
                    storageKey
            );
        } catch (ResponseStatusException exception) {
            throw exception;
        } catch (IOException | NoSuchAlgorithmException exception) {
            delete(storageKey);
            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Impossible de stocker le fichier du dataset.",
                    exception
            );
        }
    }


    public StoredDatasetFile storeGenerated(
            UUID projectId,
            UUID versionId,
            String originalFileName,
            Path generatedFile
    ) {
        String safeName = safeFileName(originalFileName);
        String extension = extensionOf(safeName);
        if (generatedFile == null
                || !Files.isRegularFile(generatedFile, LinkOption.NOFOLLOW_LINKS)
                || Files.isSymbolicLink(generatedFile)
                || !Files.isReadable(generatedFile)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Le fichier préparé n'est pas disponible."
            );
        }

        try {
            long sourceSize = Files.size(generatedFile);
            if (sourceSize <= 0 || sourceSize > MAX_FILE_SIZE_BYTES) {
                throw new ResponseStatusException(
                        HttpStatus.PAYLOAD_TOO_LARGE,
                        "Le fichier préparé est vide ou dépasse la limite de 50 Mo."
                );
            }

            String storageKey = projectId + "/" + versionId + extension;
            Path target = resolveStorageKey(storageKey);
            Files.createDirectories(target.getParent());
            MessageDigest digest = MessageDigest.getInstance("SHA-256");

            try (
                    InputStream input = new DigestInputStream(Files.newInputStream(generatedFile), digest);
                    OutputStream output = Files.newOutputStream(
                            target,
                            StandardOpenOption.CREATE_NEW,
                            StandardOpenOption.WRITE
                    )
            ) {
                input.transferTo(output);
            }

            long storedSize = Files.size(target);
            if (storedSize != sourceSize) {
                Files.deleteIfExists(target);
                throw new IOException("La taille du fichier préparé a changé pendant sa copie.");
            }

            return new StoredDatasetFile(
                    safeName,
                    SUPPORTED_EXTENSIONS.get(extension),
                    storedSize,
                    HexFormat.of().formatHex(digest.digest()),
                    storageKey
            );
        } catch (ResponseStatusException exception) {
            throw exception;
        } catch (IOException | NoSuchAlgorithmException exception) {
            delete(projectId + "/" + versionId + extension);
            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Impossible de stocker le fichier préparé.",
                    exception
            );
        }
    }

    public String redactedFileName(String originalFileName) {
        String safeName = safeFileName(originalFileName);
        String extension = extensionOf(safeName);
        String stem = safeName.substring(0, safeName.length() - extension.length());
        String result = stem + "-redacted" + extension;
        if (result.length() > 255) {
            result = stem.substring(0, Math.min(stem.length(), 255 - "-redacted".length() - extension.length()))
                    + "-redacted" + extension;
        }
        return result;
    }

    public Path resolveForRead(String storageKey) {
        Path target = resolveStorageKey(storageKey);
        if (!Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS) || Files.isSymbolicLink(target)
                || !Files.isReadable(target)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Le fichier du dataset n'est pas disponible dans le stockage local."
            );
        }
        return target;
    }


    public DownloadedDatasetFile openForRead(String storageKey, String originalFileName) {
        Path file = resolveForRead(storageKey);
        String safeName = safeFileName(originalFileName);
        String contentType = SUPPORTED_EXTENSIONS.get(extensionOf(safeName));
        try {
            return new DownloadedDatasetFile(
                    safeName,
                    contentType,
                    Files.size(file),
                    Files.newInputStream(file)
            );
        } catch (IOException exception) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Le fichier du dataset n'est pas disponible dans le stockage local.",
                    exception
            );
        }
    }

    public void delete(String storageKey) {
        try {
            Files.deleteIfExists(resolveStorageKey(storageKey));
        } catch (IOException | IllegalArgumentException ignored) {
            // Best-effort cleanup; the original processing exception remains authoritative.
        }
    }

    private void validateFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Le fichier du dataset est vide.");
        }
        if (file.getSize() > MAX_FILE_SIZE_BYTES) {
            throw new ResponseStatusException(
                    HttpStatus.PAYLOAD_TOO_LARGE,
                    "La taille maximale autorisée pour un dataset est de 50 Mo."
            );
        }
    }

    private String safeFileName(String originalFileName) {
        if (originalFileName == null || originalFileName.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Le nom du fichier est obligatoire.");
        }

        String normalized = originalFileName.replace('\\', '/');
        String fileName = normalized.substring(normalized.lastIndexOf('/') + 1);
        if (fileName.isBlank() || fileName.equals(".") || fileName.equals("..") || fileName.length() > 255) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Nom de fichier invalide.");
        }
        return fileName;
    }

    private String extensionOf(String fileName) {
        int extensionIndex = fileName.lastIndexOf('.');
        if (extensionIndex <= 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Format non supporté. Formats acceptés : CSV, JSON, JSONL, TXT, MD et PDF."
            );
        }

        String extension = fileName.substring(extensionIndex).toLowerCase(Locale.ROOT);
        if (!SUPPORTED_EXTENSIONS.containsKey(extension)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Format non supporté. Formats acceptés : CSV, JSON, JSONL, TXT, MD et PDF."
            );
        }
        return extension;
    }

    private Path resolveStorageKey(String storageKey) {
        Path resolved = root.resolve(storageKey).normalize();
        if (!resolved.startsWith(root)) {
            throw new IllegalArgumentException("Invalid dataset storage key.");
        }
        return resolved;
    }

    public record DownloadedDatasetFile(
            String originalFileName,
            String contentType,
            long fileSizeBytes,
            InputStream inputStream
    ) {
    }

    public record StoredDatasetFile(
            String originalFileName,
            String contentType,
            long fileSizeBytes,
            String sha256,
            String storageKey
    ) {
    }
}

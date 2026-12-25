#!/usr/bin/env python3
"""Create a redacted copy of a supported dataset without changing the source."""

from __future__ import annotations

import argparse
import csv
import hashlib
import json
import os
import re
import sys
from pathlib import Path
from typing import Any

EMAIL_RE = re.compile(r"\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}\b")
FRENCH_PHONE_RE = re.compile(r"(?:(?:\+|00)33|0)\s*[1-9](?:[\s.-]*\d{2}){4}")
SUPPORTED_FORMATS = {".csv", ".json", ".jsonl", ".txt", ".md"}
EMAIL_TOKEN = "[EMAIL_REDACTED]"
PHONE_TOKEN = "[PHONE_REDACTED]"


class DatasetPreparationError(ValueError):
    """Raised when a source cannot be prepared safely."""


class ReplacementCounter:
    def __init__(self) -> None:
        self.emails = 0
        self.phones = 0

    @property
    def total(self) -> int:
        return self.emails + self.phones

    def redact(self, value: str) -> str:
        value, email_count = EMAIL_RE.subn(EMAIL_TOKEN, value)
        value, phone_count = FRENCH_PHONE_RE.subn(PHONE_TOKEN, value)
        self.emails += email_count
        self.phones += phone_count
        return value


def redact_json_value(value: Any, counter: ReplacementCounter) -> Any:
    if isinstance(value, str):
        return counter.redact(value)
    if isinstance(value, list):
        return [redact_json_value(item, counter) for item in value]
    if isinstance(value, dict):
        transformed: dict[str, Any] = {}
        for key, item in value.items():
            safe_key = counter.redact(key) if isinstance(key, str) else key
            if safe_key in transformed:
                raise DatasetPreparationError(
                    "La redaction de clés JSON créerait des clés en doublon ; le fichier nécessite une revue manuelle."
                )
            transformed[safe_key] = redact_json_value(item, counter)
        return transformed
    return value


def prepare_csv(source: Path, target: Path, counter: ReplacementCounter) -> int:
    record_count = 0
    try:
        with source.open("r", encoding="utf-8-sig", newline="") as input_stream:
            reader = csv.DictReader(input_stream, strict=True)
            raw_headers = reader.fieldnames
            if not raw_headers:
                raise DatasetPreparationError("Le CSV ne contient pas d'en-tête exploitable.")
            if any(header is None or not header.strip() for header in raw_headers):
                raise DatasetPreparationError("Le CSV contient un nom de colonne vide.")
            headers = [header.strip() for header in raw_headers]
            if len(set(headers)) != len(headers):
                raise DatasetPreparationError("Le CSV contient des noms de colonnes dupliqués.")

            with target.open("w", encoding="utf-8", newline="") as output_stream:
                writer = csv.DictWriter(output_stream, fieldnames=raw_headers, extrasaction="raise")
                writer.writeheader()
                for row in reader:
                    if None in row:
                        raise DatasetPreparationError("Le CSV contient une ligne avec trop de colonnes.")
                    writer.writerow({
                        key: counter.redact(value) if isinstance(value, str) else value
                        for key, value in row.items()
                    })
                    record_count += 1
    except (UnicodeDecodeError, csv.Error) as error:
        raise DatasetPreparationError("Le CSV est invalide ou n'est pas encodé en UTF-8.") from error
    return record_count


def prepare_json(source: Path, target: Path, counter: ReplacementCounter) -> int:
    try:
        with source.open("r", encoding="utf-8-sig") as input_stream:
            value = json.load(input_stream)
    except (UnicodeDecodeError, json.JSONDecodeError) as error:
        raise DatasetPreparationError("Le JSON est invalide ou n'est pas encodé en UTF-8.") from error

    transformed = redact_json_value(value, counter)
    with target.open("w", encoding="utf-8", newline="") as output_stream:
        json.dump(transformed, output_stream, ensure_ascii=False, indent=2)
        output_stream.write("\n")

    if isinstance(value, list):
        return len(value)
    return 1


def prepare_jsonl(source: Path, target: Path, counter: ReplacementCounter) -> int:
    record_count = 0
    try:
        with source.open("r", encoding="utf-8-sig") as input_stream, target.open(
            "w", encoding="utf-8", newline=""
        ) as output_stream:
            for line_number, line in enumerate(input_stream, start=1):
                if not line.strip():
                    output_stream.write("\n")
                    continue
                try:
                    value = json.loads(line)
                except json.JSONDecodeError as error:
                    raise DatasetPreparationError(
                        f"Le JSONL contient une ligne invalide (ligne {line_number})."
                    ) from error
                json.dump(redact_json_value(value, counter), output_stream, ensure_ascii=False)
                output_stream.write("\n")
                record_count += 1
    except UnicodeDecodeError as error:
        raise DatasetPreparationError("Le JSONL n'est pas encodé en UTF-8.") from error
    return record_count


def prepare_text(source: Path, target: Path, counter: ReplacementCounter) -> int:
    try:
        content = source.read_text(encoding="utf-8-sig")
    except UnicodeDecodeError as error:
        raise DatasetPreparationError("Le fichier texte n'est pas encodé en UTF-8.") from error
    transformed = counter.redact(content)
    target.write_text(transformed, encoding="utf-8", newline="")
    return len(content.splitlines())


def prepare_dataset(file_path: str | Path, output_path: str | Path) -> dict[str, Any]:
    source = Path(file_path).expanduser().resolve()
    target = Path(output_path).expanduser().resolve()

    if source == target:
        raise DatasetPreparationError("Le fichier de sortie doit être distinct du fichier source.")
    if not source.is_file() or source.is_symlink():
        raise DatasetPreparationError("Le fichier source n'est pas disponible.")
    if not target.parent.is_dir():
        raise DatasetPreparationError("Le répertoire temporaire de sortie n'existe pas.")

    extension = source.suffix.lower()
    if extension not in SUPPORTED_FORMATS:
        raise DatasetPreparationError(
            "La préparation REDACT_EMAIL_PHONE prend en charge CSV, JSON, JSONL, TXT et Markdown uniquement."
        )
    source_size = source.stat().st_size
    if source_size <= 0 or source_size > 50 * 1024 * 1024:
        raise DatasetPreparationError("Le fichier source est vide ou dépasse la limite de 50 Mo.")
    if target.exists():
        raise DatasetPreparationError("Le fichier de sortie existe déjà.")

    temporary_target = target.with_name(target.name + ".partial")
    counter = ReplacementCounter()
    try:
        if extension == ".csv":
            record_count = prepare_csv(source, temporary_target, counter)
            format_name = "CSV"
        elif extension == ".json":
            record_count = prepare_json(source, temporary_target, counter)
            format_name = "JSON"
        elif extension == ".jsonl":
            record_count = prepare_jsonl(source, temporary_target, counter)
            format_name = "JSONL"
        else:
            record_count = prepare_text(source, temporary_target, counter)
            format_name = "MARKDOWN" if extension == ".md" else "TEXT"

        output_size = temporary_target.stat().st_size
        if output_size <= 0 or output_size > 50 * 1024 * 1024:
            raise DatasetPreparationError("Le fichier préparé est vide ou dépasse la limite de 50 Mo.")
        os.replace(temporary_target, target)
    except Exception:
        temporary_target.unlink(missing_ok=True)
        raise

    output_hash = hashlib.sha256(target.read_bytes()).hexdigest()
    return {
        "schemaVersion": "1.0",
        "transformationType": "REDACT_EMAIL_PHONE",
        "format": format_name,
        "recordCount": record_count,
        "replacedEmailOccurrences": counter.emails,
        "replacedFrenchPhoneOccurrences": counter.phones,
        "totalReplacements": counter.total,
        "inputFileSizeBytes": source_size,
        "outputFileSizeBytes": output_size,
        "outputSha256": output_hash,
        "method": "regex_heuristics",
        "reviewRequired": True,
        "classificationMustNotBeLowered": True,
        "limitations": (
            "Redaction limitée aux adresses e-mail et numéros de téléphone français reconnus par regex. "
            "Ne constitue pas une anonymisation exhaustive, une détection de toutes les données personnelles "
            "ou une garantie de conformité RGPD. Le contenu doit être revu avant tout usage."
        ),
    }


def main() -> int:
    parser = argparse.ArgumentParser(description="Prepare a redacted local dataset copy.")
    parser.add_argument("--file", required=True, help="Managed local source file.")
    parser.add_argument("--output", required=True, help="New temporary output file.")
    args = parser.parse_args()
    try:
        result = prepare_dataset(args.file, args.output)
    except DatasetPreparationError as error:
        print(str(error), file=sys.stderr)
        return 2
    except OSError:
        print("Impossible de lire la source ou d'écrire le fichier préparé.", file=sys.stderr)
        return 3
    print(json.dumps(result, ensure_ascii=False, separators=(",", ":")))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

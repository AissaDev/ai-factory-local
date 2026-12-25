#!/usr/bin/env python3
"""Profile local datasets without returning source records or cell values."""

from __future__ import annotations

import argparse
import csv
import json
import re
import sys
from collections import Counter
from datetime import date, datetime
from pathlib import Path
from typing import Any

EMAIL_RE = re.compile(r"\\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}\\b")
FRENCH_PHONE_RE = re.compile(r"(?:(?:\\+|00)33|0)\\s*[1-9](?:[\\s.-]*\\d{2}){4}")
WORD_RE = re.compile(r"\\b[\\wÀ-ÿ'-]+\\b", re.UNICODE)
SUPPORTED_FORMATS = {".csv", ".json", ".jsonl", ".txt", ".md", ".pdf"}


class DatasetProfileError(ValueError):
    """Raised when a source file cannot be profiled safely."""


class ColumnAccumulator:
    def __init__(self) -> None:
        self.non_empty = 0
        self.empty = 0
        self.types: Counter[str] = Counter()

    def add(self, value: Any) -> tuple[int, int]:
        if value is None or (isinstance(value, str) and not value.strip()):
            self.empty += 1
            return 0, 0
        self.non_empty += 1
        self.types[infer_value_type(value)] += 1
        text = value if isinstance(value, str) else json.dumps(value, ensure_ascii=False)
        return len(EMAIL_RE.findall(text)), len(FRENCH_PHONE_RE.findall(text))

    def to_dict(self) -> dict[str, Any]:
        return {
            "nonEmptyValues": self.non_empty,
            "emptyValues": self.empty,
            "inferredType": infer_aggregate_type(self.types),
        }


def infer_value_type(value: Any) -> str:
    if isinstance(value, bool):
        return "boolean"
    if isinstance(value, int):
        return "integer"
    if isinstance(value, float):
        return "number"
    if isinstance(value, (dict, list)):
        return "object" if isinstance(value, dict) else "array"
    if isinstance(value, str):
        candidate = value.strip()
        if re.fullmatch(r"0\\d+", candidate):
            return "string"
        lowered = candidate.lower()
        if lowered in {"true", "false", "oui", "non"}:
            return "boolean"
        try:
            int(candidate)
            return "integer"
        except ValueError:
            pass
        try:
            float(candidate.replace(",", "."))
            return "number"
        except ValueError:
            pass
        try:
            datetime.fromisoformat(candidate.replace("Z", "+00:00"))
            return "datetime"
        except ValueError:
            try:
                date.fromisoformat(candidate)
                return "date"
            except ValueError:
                return "string"
    return "string"


def infer_aggregate_type(types: Counter[str]) -> str:
    if not types:
        return "unknown"
    names = set(types)
    if names <= {"integer", "number"}:
        return "number" if "number" in names else "integer"
    return next(iter(names)) if len(names) == 1 else "mixed"


def build_column_profile(accumulators: dict[str, ColumnAccumulator]) -> list[dict[str, Any]]:
    return [
        {"name": name, **accumulator.to_dict()}
        for name, accumulator in accumulators.items()
    ]


def profile_csv(path: Path) -> tuple[dict[str, Any], int, int]:
    accumulators: dict[str, ColumnAccumulator] = {}
    records = 0
    emails = phones = 0
    with path.open("r", encoding="utf-8-sig", newline="") as stream:
        reader = csv.DictReader(stream)
        if not reader.fieldnames:
            raise DatasetProfileError("Le fichier CSV ne contient pas d'en-tête exploitable.")
        raw_headers = reader.fieldnames
        if any(header is None or not header.strip() for header in raw_headers):
            raise DatasetProfileError("Le fichier CSV contient un nom de colonne vide.")
        headers = [header.strip() for header in raw_headers]
        if len(set(headers)) != len(headers):
            raise DatasetProfileError("Le fichier CSV contient des noms de colonnes dupliqués.")
        accumulators = {header: ColumnAccumulator() for header in headers}
        for row in reader:
            records += 1
            for raw_header, header in zip(raw_headers, headers):
                email_count, phone_count = accumulators[header].add(row.get(raw_header))
                emails += email_count
                phones += phone_count
    return {
        "recordCount": records,
        "columnCount": len(headers),
        "columns": build_column_profile(accumulators),
    }, emails, phones


def profile_object_records(records: list[Any]) -> tuple[dict[str, Any], int, int]:
    if not records:
        return {"recordCount": 0, "columnCount": 0, "columns": []}, 0, 0
    if not all(isinstance(record, dict) for record in records):
        emails = phones = 0
        for record in records:
            text = record if isinstance(record, str) else json.dumps(record, ensure_ascii=False)
            emails += len(EMAIL_RE.findall(text))
            phones += len(FRENCH_PHONE_RE.findall(text))
        return {
            "recordCount": len(records),
            "columnCount": 0,
            "columns": [],
            "recordType": "mixed" if len({infer_value_type(item) for item in records}) > 1 else infer_value_type(records[0]),
        }, emails, phones

    accumulators: dict[str, ColumnAccumulator] = {}
    emails = phones = 0
    for record in records:
        for key, value in record.items():
            name = str(key)
            accumulator = accumulators.setdefault(name, ColumnAccumulator())
            email_count, phone_count = accumulator.add(value)
            emails += email_count
            phones += phone_count
    return {
        "recordCount": len(records),
        "columnCount": len(accumulators),
        "columns": build_column_profile(accumulators),
    }, emails, phones


def profile_json(path: Path) -> tuple[dict[str, Any], int, int]:
    try:
        with path.open("r", encoding="utf-8-sig") as stream:
            value = json.load(stream)
    except (UnicodeDecodeError, json.JSONDecodeError) as error:
        raise DatasetProfileError("Le fichier JSON est invalide ou n'est pas encodé en UTF-8.") from error
    records = value if isinstance(value, list) else [value]
    return profile_object_records(records)


def profile_jsonl(path: Path) -> tuple[dict[str, Any], int, int]:
    records: list[Any] = []
    try:
        with path.open("r", encoding="utf-8-sig") as stream:
            for line_number, line in enumerate(stream, start=1):
                if not line.strip():
                    continue
                try:
                    records.append(json.loads(line))
                except json.JSONDecodeError as error:
                    raise DatasetProfileError(
                        f"Le JSONL contient une ligne invalide (ligne {line_number})."
                    ) from error
    except UnicodeDecodeError as error:
        raise DatasetProfileError("Le fichier JSONL n'est pas encodé en UTF-8.") from error
    return profile_object_records(records)


def profile_text(path: Path) -> tuple[dict[str, Any], int, int]:
    try:
        content = path.read_text(encoding="utf-8-sig")
    except UnicodeDecodeError as error:
        raise DatasetProfileError("Le fichier texte n'est pas encodé en UTF-8.") from error
    return {
        "characterCount": len(content),
        "wordCount": len(WORD_RE.findall(content)),
        "lineCount": len(content.splitlines()),
    }, len(EMAIL_RE.findall(content)), len(FRENCH_PHONE_RE.findall(content))


def profile_pdf(path: Path) -> tuple[dict[str, Any], int, int]:
    try:
        from pypdf import PdfReader
    except ImportError as error:
        raise DatasetProfileError("Le moteur PDF nécessite l'installation de la dépendance pypdf.") from error

    try:
        reader = PdfReader(str(path), strict=True)
        page_count = len(reader.pages)
        character_count = word_count = emails = phones = empty_pages = 0
        for page in reader.pages:
            text = page.extract_text() or ""
            character_count += len(text)
            word_count += len(WORD_RE.findall(text))
            emails += len(EMAIL_RE.findall(text))
            phones += len(FRENCH_PHONE_RE.findall(text))
            if not text.strip():
                empty_pages += 1
    except Exception as error:  # pypdf exposes several parser exceptions
        raise DatasetProfileError("Le PDF est illisible ou endommagé.") from error

    return {
        "pageCount": page_count,
        "characterCount": character_count,
        "wordCount": word_count,
        "emptyTextPages": empty_pages,
    }, emails, phones


def profile_dataset(file_path: str | Path) -> dict[str, Any]:
    path = Path(file_path).expanduser().resolve()
    if not path.is_file():
        raise DatasetProfileError("Le fichier du dataset est introuvable.")
    extension = path.suffix.lower()
    if extension not in SUPPORTED_FORMATS:
        raise DatasetProfileError("Le format du fichier n'est pas pris en charge.")

    size = path.stat().st_size
    if size == 0:
        raise DatasetProfileError("Le fichier du dataset est vide.")

    if extension == ".csv":
        details, emails, phones = profile_csv(path)
        format_name = "CSV"
    elif extension == ".json":
        details, emails, phones = profile_json(path)
        format_name = "JSON"
    elif extension == ".jsonl":
        details, emails, phones = profile_jsonl(path)
        format_name = "JSONL"
    elif extension in {".txt", ".md"}:
        details, emails, phones = profile_text(path)
        format_name = "MARKDOWN" if extension == ".md" else "TEXT"
    else:
        details, emails, phones = profile_pdf(path)
        format_name = "PDF"

    return {
        "schemaVersion": "1.0",
        "format": format_name,
        "fileSizeBytes": size,
        "details": details,
        "piiDetection": {
            "emailOccurrences": emails,
            "frenchPhoneOccurrences": phones,
            "method": "regex_heuristics",
            "limitations": "Détection indicative limitée aux formats e-mail et téléphone français ; ce résultat ne constitue pas une garantie d'anonymisation ou de conformité RGPD.",
        },
    }


def main() -> int:
    parser = argparse.ArgumentParser(description="Profile a local AI Factory dataset.")
    parser.add_argument("--file", required=True, help="Local path managed by AI Factory.")
    args = parser.parse_args()
    try:
        result = profile_dataset(args.file)
    except DatasetProfileError as error:
        print(str(error), file=sys.stderr)
        return 2
    print(json.dumps(result, ensure_ascii=False, separators=(",", ":")))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

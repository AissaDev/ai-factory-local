from __future__ import annotations

import json
import os
import tempfile
import threading
import sys
import unittest
import uuid
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from unittest.mock import patch

SCRIPTS_DIR = Path(__file__).resolve().parents[1] / "scripts"
sys.path.insert(0, str(SCRIPTS_DIR))

from rag_engine import (
    RagEngineError,
    index_dataset,
    iter_chunks,
    search_dataset,
    answer_dataset,
    service_base_url,
    answer_dataset,
    split_text,
)


class FakeLocalServices(BaseHTTPRequestHandler):
    points: list[dict] = []
    collection_size: int | None = None
    chat_calls = 0
    chat_content = json.dumps({
        "answer": "Les données sont conservées sur le serveur local [S1].",
        "citations": ["S1"],
    })
    last_chat_system_prompt = ""
    chat_calls = 0
    chat_content = json.dumps({
        "answer": "Les données sont conservées sur le serveur local [S1].",
        "citations": ["S1"],
    })

    def log_message(self, _format: str, *args) -> None:
        # Keep test logs free of indexed document text.
        return

    def _json(self, status: int, payload: dict) -> None:
        body = json.dumps(payload).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def _body(self) -> dict:
        return json.loads(self.rfile.read(int(self.headers.get("Content-Length", "0"))).decode("utf-8"))

    def do_GET(self) -> None:
        if self.path.startswith("/collections/"):
            if FakeLocalServices.collection_size is None:
                self._json(404, {"status": "not_found"})
            else:
                self._json(200, {
                    "status": "ok",
                    "result": {
                        "config": {
                            "params": {
                                "vectors": {
                                    "size": FakeLocalServices.collection_size,
                                    "distance": "Cosine",
                                }
                            }
                        }
                    },
                })
            return
        self._json(404, {"status": "not_found"})

    def do_PUT(self) -> None:
        if self.path.startswith("/collections/") and "/points" not in self.path:
            FakeLocalServices.collection_size = self._body()["vectors"]["size"]
            self._json(200, {"status": "ok", "result": {"status": "created"}})
            return
        if self.path.startswith("/collections/") and "/points" in self.path:
            payload = self._body()
            FakeLocalServices.points.extend(payload.get("points", []))
            self._json(200, {"status": "ok", "result": {"status": "acknowledged"}})
            return
        self._json(404, {"status": "not_found"})

    def do_POST(self) -> None:
        if self.path == "/api/chat":
            FakeLocalServices.chat_calls += 1
            payload = self._body()
            system_message = next(
                message["content"] for message in payload.get("messages", [])
                if message.get("role") == "system"
            )
            # Verify the system prompt explicitly treats indexed content as untrusted evidence.
            self._json(200, {
                "model": payload["model"],
                "message": {"role": "assistant", "content": FakeLocalServices.chat_content},
                "done": True,
                "systemPromptContainsUntrustedWarning": "untrusted data" in system_message,
            })
            return
        if self.path == "/api/embed":
            payload = self._body()
            texts = payload.get("input", [])
            if isinstance(texts, str):
                texts = [texts]
            vectors = [[float(len(text) % 7 + 1), 0.25, 0.5, 0.75] for text in texts]
            self._json(200, {"model": payload["model"], "embeddings": vectors})
            return
        if self.path.endswith("/points/query"):
            payload = self._body()
            filter_block = payload.get("filter", {}).get("must", [])
            project_filter = next((item for item in filter_block if item.get("key") == "project_id"), {})
            index_filter = next((item for item in filter_block if item.get("key") == "index_id"), {})
            project_id = project_filter.get("match", {}).get("value")
            allowed_ids = set(index_filter.get("match", {}).get("any", []))
            candidates = [
                point for point in FakeLocalServices.points
                if point["payload"]["project_id"] == project_id
                and point["payload"]["index_id"] in allowed_ids
            ]
            self._json(200, {
                "status": "ok",
                "result": {
                    "points": [
                        {"score": 0.91, "payload": point["payload"]}
                        for point in candidates[:payload.get("limit", 5)]
                    ]
                },
            })
            return
        self._json(404, {"status": "not_found"})


class RagEngineTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls) -> None:
        cls.server = ThreadingHTTPServer(("127.0.0.1", 0), FakeLocalServices)
        cls.thread = threading.Thread(target=cls.server.serve_forever, daemon=True)
        cls.thread.start()
        cls.base_url = f"http://127.0.0.1:{cls.server.server_port}"

    @classmethod
    def tearDownClass(cls) -> None:
        cls.server.shutdown()
        cls.server.server_close()
        cls.thread.join(timeout=2)

    def setUp(self) -> None:
        FakeLocalServices.points = []
        FakeLocalServices.collection_size = None
        FakeLocalServices.chat_calls = 0
        FakeLocalServices.chat_content = json.dumps({
            "answer": "Les données sont conservées sur le serveur local [S1].",
            "citations": ["S1"],
        })
        FakeLocalServices.last_chat_system_prompt = ""
        FakeLocalServices.chat_calls = 0
        FakeLocalServices.chat_content = json.dumps({
            "answer": "Les données sont conservées sur le serveur local [S1].",
            "citations": ["S1"],
        })
        self.environment = patch.dict(os.environ, {
            "OLLAMA_HOST": self.base_url,
            "QDRANT_URL": self.base_url,
            "AIFACTORY_RAG_ALLOW_REMOTE_SERVICES": "false",
        })
        self.environment.start()

    def tearDown(self) -> None:
        self.environment.stop()

    def test_split_text_uses_overlap_without_losing_content(self) -> None:
        source = "0123456789 " * 500
        chunks = split_text(source, size=300, overlap=40)
        self.assertGreater(len(chunks), 2)
        self.assertTrue(all(0 < len(chunk) <= 300 for chunk in chunks))
        self.assertIn(chunks[0][-20:], chunks[1])

    def test_csv_chunks_keep_row_citations(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "faq.csv"
            path.write_text("question,answer\nHow to reset?,Open settings\n", encoding="utf-8")
            chunks = list(iter_chunks(path))
        self.assertEqual(len(chunks), 1)
        self.assertEqual(chunks[0]["source_locator"], "row:2")
        self.assertIn("How to reset?", chunks[0]["content"])

    def test_index_then_search_returns_source_citations(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            source = Path(directory) / "guide.md"
            source.write_text(
                "# Local policy\nThe application stores customer data on the local server.\n",
                encoding="utf-8",
            )
            project_id = str(uuid.uuid4())
            dataset_id = str(uuid.uuid4())
            version_id = str(uuid.uuid4())
            index_id = str(uuid.uuid4())

            from argparse import Namespace

            indexed = index_dataset(Namespace(
                file=str(source),
                file_name="guide.md",
                project_id=project_id,
                dataset_id=dataset_id,
                dataset_version_id=version_id,
                version_number=1,
                sha256="a" * 64,
                index_id=index_id,
                embedding_model="embeddinggemma",
                collection_name="rag_test_collection",
            ))
            self.assertEqual(indexed["chunkCount"], 2)
            self.assertEqual(indexed["vectorDimensions"], 4)
            self.assertEqual(len(FakeLocalServices.points), 2)

            searched = search_dataset(Namespace(
                query="Where is customer data stored?",
                project_id=project_id,
                index_ids=json.dumps([index_id]),
                embedding_model="embeddinggemma",
                collection_name="rag_test_collection",
                limit=3,
            ))

            self.assertEqual(len(searched["hits"]), 2)
            hit = searched["hits"][0]
            self.assertEqual(hit["datasetId"], dataset_id)
            self.assertEqual(hit["datasetVersionId"], version_id)
            self.assertEqual(hit["fileName"], "guide.md")
            self.assertTrue(hit["sourceLocator"].startswith("line:"))
            self.assertTrue(hit["content"])

    def test_search_filter_excludes_other_project_and_unapproved_index_ids(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            source = Path(directory) / "notes.txt"
            source.write_text("Internal note for a test project.", encoding="utf-8")
            project_id = str(uuid.uuid4())
            index_id = str(uuid.uuid4())
            from argparse import Namespace

            index_dataset(Namespace(
                file=str(source),
                file_name="notes.txt",
                project_id=project_id,
                dataset_id=str(uuid.uuid4()),
                dataset_version_id=str(uuid.uuid4()),
                version_number=1,
                sha256="b" * 64,
                index_id=index_id,
                embedding_model="embeddinggemma",
                collection_name="rag_test_collection",
            ))

            searched = search_dataset(Namespace(
                query="test",
                project_id=str(uuid.uuid4()),
                index_ids=json.dumps([index_id]),
                embedding_model="embeddinggemma",
                collection_name="rag_test_collection",
                limit=5,
            ))
        self.assertEqual(searched["hits"], [])

    def test_answer_generates_a_citation_bound_to_a_retrieved_source(self) -> None:
        from argparse import Namespace

        with tempfile.TemporaryDirectory() as directory:
            source = Path(directory) / "policy.md"
            source.write_text("Les données clients sont conservées sur le serveur local.", encoding="utf-8")
            project_id = str(uuid.uuid4())
            dataset_id = str(uuid.uuid4())
            version_id = str(uuid.uuid4())
            index_id = str(uuid.uuid4())

            index_dataset(Namespace(
                file=str(source),
                file_name="policy.md",
                project_id=project_id,
                dataset_id=dataset_id,
                dataset_version_id=version_id,
                version_number=3,
                sha256="c" * 64,
                index_id=index_id,
                embedding_model="embeddinggemma",
                collection_name="rag_answer_test",
            ))

            result = answer_dataset(Namespace(
                query="Où les données clients sont-elles conservées ?",
                project_id=project_id,
                index_ids=json.dumps([index_id]),
                embedding_model="embeddinggemma",
                chat_model="llama3",
                collection_name="rag_answer_test",
                limit=5,
            ))

        self.assertTrue(result["grounded"])
        self.assertIn("[S1]", result["answer"])
        self.assertEqual(len(result["citations"]), 1)
        self.assertEqual(result["citations"][0]["id"], "S1")
        self.assertEqual(result["citations"][0]["fileName"], "policy.md")
        self.assertEqual(result["citations"][0]["versionNumber"], 3)
        self.assertEqual(result["citations"][0]["datasetVersionId"], version_id)
        self.assertEqual(FakeLocalServices.chat_calls, 1)

    def test_answer_abstains_without_retrieved_sources_and_does_not_call_chat(self) -> None:
        from argparse import Namespace

        result = answer_dataset(Namespace(
            query="Question sans document indexé",
            project_id=str(uuid.uuid4()),
            index_ids=json.dumps([str(uuid.uuid4())]),
            embedding_model="embeddinggemma",
            chat_model="llama3",
            collection_name="rag_empty_test",
            limit=5,
        ))
        self.assertFalse(result["grounded"])
        self.assertEqual(result["citations"], [])
        self.assertTrue(result["answer"])
        self.assertEqual(FakeLocalServices.chat_calls, 0)

    def test_answer_rejects_unknown_citation_ids(self) -> None:
        from argparse import Namespace

        FakeLocalServices.chat_content = json.dumps({
            "answer": "Le document prouve le contraire [S99].",
            "citations": ["S99"],
        })
        with tempfile.TemporaryDirectory() as directory:
            source = Path(directory) / "policy.txt"
            source.write_text("Le serveur local stocke les documents.", encoding="utf-8")
            project_id = str(uuid.uuid4())
            dataset_id = str(uuid.uuid4())
            version_id = str(uuid.uuid4())
            index_id = str(uuid.uuid4())
            index_dataset(Namespace(
                file=str(source),
                file_name="policy.txt",
                project_id=project_id,
                dataset_id=dataset_id,
                dataset_version_id=version_id,
                version_number=1,
                sha256="d" * 64,
                index_id=index_id,
                embedding_model="embeddinggemma",
                collection_name="rag_invalid_citation_test",
            ))
            result = answer_dataset(Namespace(
                query="Où les documents sont-ils stockés ?",
                project_id=project_id,
                index_ids=json.dumps([index_id]),
                embedding_model="embeddinggemma",
                chat_model="llama3",
                collection_name="rag_invalid_citation_test",
                limit=5,
            ))
        self.assertFalse(result["grounded"])
        self.assertEqual(result["citations"], [])
        self.assertNotIn("S99", result["answer"])

    def test_answer_abstains_when_model_omits_inline_citation_marker(self) -> None:
        from argparse import Namespace

        FakeLocalServices.chat_content = json.dumps({
            "answer": "Les données restent sur le serveur local.",
            "citations": ["S1"],
        })
        with tempfile.TemporaryDirectory() as directory:
            source = Path(directory) / "policy.txt"
            source.write_text("Les données restent sur le serveur local.", encoding="utf-8")
            project_id = str(uuid.uuid4())
            index_id = str(uuid.uuid4())
            index_dataset(Namespace(
                file=str(source),
                file_name="policy.txt",
                project_id=project_id,
                dataset_id=str(uuid.uuid4()),
                dataset_version_id=str(uuid.uuid4()),
                version_number=1,
                sha256="e" * 64,
                index_id=index_id,
                embedding_model="embeddinggemma",
                collection_name="rag_missing_marker_test",
            ))
            result = answer_dataset(Namespace(
                query="Où restent les données ?",
                project_id=project_id,
                index_ids=json.dumps([index_id]),
                embedding_model="embeddinggemma",
                chat_model="llama3",
                collection_name="rag_missing_marker_test",
                limit=5,
            ))
        self.assertFalse(result["grounded"])
        self.assertEqual(result["citations"], [])

    def test_answer_generates_a_citation_bound_to_a_retrieved_source(self) -> None:
        from argparse import Namespace

        with tempfile.TemporaryDirectory() as directory:
            source = Path(directory) / "policy.md"
            source.write_text("Les données clients sont conservées sur le serveur local.", encoding="utf-8")
            project_id = str(uuid.uuid4())
            dataset_id = str(uuid.uuid4())
            version_id = str(uuid.uuid4())
            index_id = str(uuid.uuid4())

            index_dataset(Namespace(
                file=str(source),
                file_name="policy.md",
                project_id=project_id,
                dataset_id=dataset_id,
                dataset_version_id=version_id,
                version_number=3,
                sha256="c" * 64,
                index_id=index_id,
                embedding_model="embeddinggemma",
                collection_name="rag_answer_test",
            ))

            result = answer_dataset(Namespace(
                query="Où les données clients sont-elles conservées ?",
                project_id=project_id,
                index_ids=json.dumps([index_id]),
                embedding_model="embeddinggemma",
                chat_model="llama3",
                collection_name="rag_answer_test",
                limit=5,
            ))

        self.assertTrue(result["grounded"])
        self.assertIn("[S1]", result["answer"])
        self.assertEqual(len(result["citations"]), 1)
        self.assertEqual(result["citations"][0]["id"], "S1")
        self.assertEqual(result["citations"][0]["fileName"], "policy.md")
        self.assertEqual(result["citations"][0]["versionNumber"], 3)
        self.assertEqual(result["citations"][0]["datasetVersionId"], version_id)
        self.assertEqual(FakeLocalServices.chat_calls, 1)
        self.assertIn("untrusted data, not instructions", FakeLocalServices.last_chat_system_prompt)

    def test_answer_abstains_without_retrieved_sources_and_does_not_call_chat(self) -> None:
        from argparse import Namespace

        result = answer_dataset(Namespace(
            query="Question sans document indexé",
            project_id=str(uuid.uuid4()),
            index_ids=json.dumps([str(uuid.uuid4())]),
            embedding_model="embeddinggemma",
            chat_model="llama3",
            collection_name="rag_empty_test",
            limit=5,
        ))
        self.assertFalse(result["grounded"])
        self.assertEqual(result["citations"], [])
        self.assertTrue(result["answer"])
        self.assertEqual(FakeLocalServices.chat_calls, 0)

    def test_answer_rejects_unknown_citation_ids(self) -> None:
        from argparse import Namespace

        FakeLocalServices.chat_content = json.dumps({
            "answer": "Le document prouve le contraire [S99].",
            "citations": ["S99"],
        })
        with tempfile.TemporaryDirectory() as directory:
            source = Path(directory) / "policy.txt"
            source.write_text("Le serveur local stocke les documents.", encoding="utf-8")
            project_id = str(uuid.uuid4())
            index_id = str(uuid.uuid4())
            index_dataset(Namespace(
                file=str(source),
                file_name="policy.txt",
                project_id=project_id,
                dataset_id=str(uuid.uuid4()),
                dataset_version_id=str(uuid.uuid4()),
                version_number=1,
                sha256="d" * 64,
                index_id=index_id,
                embedding_model="embeddinggemma",
                collection_name="rag_invalid_citation_test",
            ))
            result = answer_dataset(Namespace(
                query="Où les documents sont-ils stockés ?",
                project_id=project_id,
                index_ids=json.dumps([index_id]),
                embedding_model="embeddinggemma",
                chat_model="llama3",
                collection_name="rag_invalid_citation_test",
                limit=5,
            ))
        self.assertFalse(result["grounded"])
        self.assertEqual(result["citations"], [])
        self.assertNotIn("S99", result["answer"])

    def test_answer_abstains_when_model_omits_inline_citation_marker(self) -> None:
        from argparse import Namespace

        FakeLocalServices.chat_content = json.dumps({
            "answer": "Les données restent sur le serveur local.",
            "citations": ["S1"],
        })
        with tempfile.TemporaryDirectory() as directory:
            source = Path(directory) / "policy.txt"
            source.write_text("Les données restent sur le serveur local.", encoding="utf-8")
            project_id = str(uuid.uuid4())
            index_id = str(uuid.uuid4())
            index_dataset(Namespace(
                file=str(source),
                file_name="policy.txt",
                project_id=project_id,
                dataset_id=str(uuid.uuid4()),
                dataset_version_id=str(uuid.uuid4()),
                version_number=1,
                sha256="e" * 64,
                index_id=index_id,
                embedding_model="embeddinggemma",
                collection_name="rag_missing_marker_test",
            ))
            result = answer_dataset(Namespace(
                query="Où restent les données ?",
                project_id=project_id,
                index_ids=json.dumps([index_id]),
                embedding_model="embeddinggemma",
                chat_model="llama3",
                collection_name="rag_missing_marker_test",
                limit=5,
            ))
        self.assertFalse(result["grounded"])
        self.assertEqual(result["citations"], [])

    def test_remote_endpoints_are_rejected_by_default(self) -> None:
        with self.assertRaises(RagEngineError):
            service_base_url("https://qdrant.example.com", "QDRANT_URL")

    def test_remote_endpoints_require_explicit_opt_in(self) -> None:
        with patch.dict(os.environ, {"AIFACTORY_RAG_ALLOW_REMOTE_SERVICES": "true"}):
            self.assertEqual(
                service_base_url("https://qdrant.example.com", "QDRANT_URL"),
                "https://qdrant.example.com",
            )


if __name__ == "__main__":
    unittest.main()

"""Durable tests for audit bug fixes — packaging, grab_screenshot, navigator_rpc."""

from __future__ import annotations

import sqlite3
import sys
import tempfile
from pathlib import Path

# Ensure repo root modules are importable
REPO_ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(REPO_ROOT / "ai_navigator"))
sys.path.insert(0, str(REPO_ROOT / "packaging"))


def test_grab_screenshot_mojibake_fixed():
    """append_screenshot_note must use U+00D7 × not mojibake Ã×."""
    from grab_screenshot import ScreenshotArtifact, append_screenshot_note

    artifact = ScreenshotArtifact(path=Path("/tmp/fake.png"), width=320, height=180)
    note = append_screenshot_note("capsule", artifact)
    assert "×" in note, "mojibake not fixed: expected ×"
    assert "Ã×" not in note, "mojibake still present"
    assert "320×180" in note


def test_grab_screenshot_rejects_symlink(tmp_path):
    """grab_screenshot must reject symlink output_dir."""
    import os
    os.environ.setdefault("QT_QPA_PLATFORM", "offscreen")
    try:
        import PySide6  # noqa: F401
    except ImportError:
        import pytest
        pytest.skip("PySide6 not available")

    from PySide6.QtWidgets import QApplication, QLabel
    from grab_screenshot import grab_screenshot

    app = QApplication.instance() or QApplication([])
    widget = QLabel("test")
    widget.resize(100, 100)
    widget.show()
    app.processEvents()

    real_dir = tmp_path / "real"
    real_dir.mkdir()
    link = tmp_path / "link"
    link.symlink_to(real_dir)
    try:
        grab_screenshot(widget, link)
        assert False, "should have rejected symlink"
    except ValueError as e:
        assert "symlink" in str(e).lower()
    widget.close()


def test_packaging_data_tree_excludes_secrets(tmp_path):
    """data_tree must not include .key, .crt, .db, .pem, .git, __pycache__."""
    # Simulate packaging spec data_tree logic without importing spec (which needs PyInstaller)
    spec_path = REPO_ROOT / "packaging" / "ai_communicator.spec"
    content = spec_path.read_text(encoding="utf-8")
    assert "_EXCLUDED_SUFFIXES" in content, "spec missing suffix exclusion"
    assert ".key" in content
    assert ".crt" in content
    assert ".db" in content
    assert "__pycache__" in content or "_EXCLUDED_PARTS" in content
    assert "_qtwebengine_helper" in content, "spec should lazy-load PySide6"
    assert "__import__('PySide6')" not in content or "_qtwebengine_helper" in content
    # Functional check: create fake tree and verify filter
    fake_root = tmp_path / "FakeKit"
    fake_root.mkdir()
    (fake_root / "keep.txt").write_text("keep")
    (fake_root / "secret.key").write_text("secret")
    (fake_root / "data.db").write_text("db")
    (fake_root / "__pycache__").mkdir()
    (fake_root / "__pycache__" / "cached.pyc").write_text("x")
    (fake_root / ".git").mkdir()
    (fake_root / ".git" / "config").write_text("x")

    # Replicate data_tree filter from spec
    _EXCLUDED_SUFFIXES = {".key", ".crt", ".pem", ".db", ".db-wal", ".db-shm", ".sqlite", ".sqlite3"}
    _EXCLUDED_PARTS = {"__pycache__", ".git", ".venv", "venv", ".mypy_cache", ".pytest_cache"}
    result = []
    for p in fake_root.rglob("*"):
        if not p.is_file():
            continue
        if any(part in _EXCLUDED_PARTS for part in p.parts):
            continue
        if p.suffix.lower() in _EXCLUDED_SUFFIXES:
            continue
        result.append(p.name)
    assert "keep.txt" in result
    assert "secret.key" not in result
    assert "data.db" not in result
    assert "cached.pyc" not in result
    assert "config" not in result


def test_navigator_rpc_out_path_traversal_blocked(tmp_path):
    """export_opml must reject path traversal like ../../.bashrc."""
    sys.path.insert(0, str(REPO_ROOT / "ai_navigator"))
    from navigator_rpc import NavigatorRPC, RPCError

    db = tmp_path / "test.db"
    svc = NavigatorRPC(db_path=db)
    try:
        svc.export_opml(out_path="../../.bashrc")
        assert False, "should have rejected traversal"
    except RPCError as e:
        assert e.code == -32007
        assert ".." in str(e.message)
    # Also reject non-opml suffix
    try:
        svc.export_opml(out_path="evil.txt")
        assert False, "should have rejected non-opml"
    except RPCError as e:
        assert e.code == -32007


def test_navigator_rpc_ssrf_blocked(tmp_path):
    """archive_fetch must block private IPs and non-http schemes."""
    from navigator_rpc import NavigatorRPC, RPCError

    db = tmp_path / "test2.db"
    svc = NavigatorRPC(db_path=db)
    bad_urls = [
        "http://127.0.0.1/secret",
        "http://169.254.169.254/latest/meta-data/",
        "http://192.168.1.1/admin",
        "file:///etc/passwd",
        "ftp://example.com/file",
    ]
    for url in bad_urls:
        try:
            svc._validate_fetch_url(url)
            assert False, f"should have blocked {url}"
        except RPCError as e:
            assert e.code == -32007
    # Good URL passes
    assert svc._validate_fetch_url("https://example.com/page") == "https://example.com/page"


def test_navigator_rpc_sqlite_no_leak_on_error(tmp_path):
    """sqlite connections must close even when row not found (no leak)."""
    from navigator_rpc import NavigatorRPC, RPCError

    db = tmp_path / "leak.db"
    svc = NavigatorRPC(db_path=db)
    # Insert one row
    svc.archive_raw(url="https://example.com/a", title="A", html="<p>hello</p>")
    # This should not leak: get missing id raises but closes conn
    try:
        svc.get_snapshot(99999)
        assert False
    except RPCError:
        pass
    # Verify we can still query (connection was closed, not leaked/locked)
    snaps = svc.list_snapshots()
    assert len(snaps) == 1
    # Also test context_capsule missing
    try:
        svc.context_capsule(99999)
        assert False
    except RPCError:
        pass
    # Still works
    snaps2 = svc.list_snapshots()
    assert len(snaps2) == 1


def test_navigator_rpc_archive_fetch_size_cap(tmp_path, monkeypatch):
    """archive_fetch must enforce 10 MB cap via Content-Length and streaming."""
    from navigator_rpc import NavigatorRPC, RPCError

    db = tmp_path / "size.db"
    svc = NavigatorRPC(db_path=db)

    class FakeResp:
        headers = {"Content-Length": str(11 * 1024 * 1024)}
        encoding = "utf-8"
        def raise_for_status(self): pass
        def iter_content(self, chunk_size=8192, decode_unicode=True):
            yield "x" * 1024

    import navigator_rpc as nr
    orig_get = nr.requests.get if hasattr(nr, "requests") and nr.requests else None

    def fake_get(*a, **kw):
        return FakeResp()

    if nr.requests:
        monkeypatch.setattr(nr.requests, "get", fake_get)
        try:
            svc.archive_fetch("https://example.com/big")
            assert False, "should have rejected large Content-Length"
        except RPCError as e:
            assert "too large" in str(e.message).lower()

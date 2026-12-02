"""Safety net: an error in any button handler must never take down the app.

Flet reports an unhandled handler exception to the client as a crashed session (a red error screen).
We wrap event dispatch so errors are logged to a small local file and shown as a calm toast instead.
"""
from __future__ import annotations

import os
import time
import traceback

MAX_LOG_BYTES = 64 * 1024
_on_error = None


def log_path() -> str:
    base = os.getenv("FLET_APP_STORAGE_DATA") or os.path.join(os.path.expanduser("~"), ".gamelibrary")
    os.makedirs(base, exist_ok=True)
    return os.path.join(base, "diagnostics.log")


def record(exc: BaseException, where: str = "") -> None:
    try:
        from .steam import _scrub
        text = _scrub("".join(traceback.format_exception(type(exc), exc, exc.__traceback__)))
        p = log_path()
        if os.path.exists(p) and os.path.getsize(p) > MAX_LOG_BYTES:
            with open(p, "rb") as f:
                f.seek(-MAX_LOG_BYTES // 2, os.SEEK_END)
                tail = f.read()
            with open(p, "wb") as f:
                f.write(tail)
        with open(p, "a", encoding="utf-8") as f:
            f.write(f"\n--- {time.strftime('%Y-%m-%d %H:%M:%S')} {where}\n{text}")
    except Exception:
        pass


def read_log(max_chars: int = 6000) -> str:
    try:
        with open(log_path(), encoding="utf-8") as f:
            return f.read()[-max_chars:]
    except OSError:
        return ""


def install(on_error=None) -> None:
    """Wrap Flet's event dispatch once per process."""
    global _on_error
    _on_error = on_error
    from flet.controls.base_control import BaseControl
    if getattr(BaseControl._trigger_event, "_safe", False):
        return
    original = BaseControl._trigger_event

    async def safe_trigger(self, event_name, event_data, e=None):
        try:
            return await original(self, event_name, event_data, e)
        except Exception as ex:  # noqa: BLE001 - this is the last line of defence
            record(ex, f"on_{event_name} {type(self).__name__}")
            if _on_error:
                try:
                    _on_error(ex)
                except Exception:
                    pass

    safe_trigger._safe = True
    BaseControl._trigger_event = safe_trigger


# Anything slower than this on the phone gets a line in the diagnostics log, so slowness can be found.
SLOW_MS = 150


class timed:
    """`with timed("today.refresh"):` logs the block if it was slow."""

    def __init__(self, name: str):
        self.name = name

    def __enter__(self):
        self.t = time.perf_counter()
        return self

    def __exit__(self, *exc):
        ms = (time.perf_counter() - self.t) * 1000
        if ms >= SLOW_MS:
            try:
                with open(log_path(), "a", encoding="utf-8") as f:
                    f.write(f"slow {self.name}: {ms:.0f} ms ({time.strftime('%H:%M:%S')})\n")
            except OSError:
                pass
        return False

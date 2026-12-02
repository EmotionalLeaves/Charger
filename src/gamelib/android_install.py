"""In-app APK install on Android through pyjnius.

Uses the FileProvider that Flet's Android template already declares
(`<package>.provider`, which covers the cache and files folders). Every function
returns False instead of raising, so callers can fall back to the browser link.
"""
from __future__ import annotations

import os
import traceback

APK_MIME = "application/vnd.android.package-archive"


def _activity():
    from jnius import autoclass  # only present in Android builds
    host = os.getenv("MAIN_ACTIVITY_HOST_CLASS_NAME")
    if not host:
        return None
    return autoclass(host).mActivity


def available() -> bool:
    try:
        return _activity() is not None
    except Exception:
        return False


def cache_dir() -> str | None:
    try:
        return str(_activity().getCacheDir().getAbsolutePath())
    except Exception:
        return None


def can_install() -> bool:
    """Has the user allowed this app to install updates ("Install unknown apps")?"""
    try:
        from jnius import autoclass
        Build = autoclass("android.os.Build$VERSION")
        if Build.SDK_INT < 26:
            return True
        return bool(_activity().getPackageManager().canRequestPackageInstalls())
    except Exception:
        return False


def open_install_permission_settings() -> bool:
    try:
        from jnius import autoclass
        Intent = autoclass("android.content.Intent")
        Settings = autoclass("android.provider.Settings")
        Uri = autoclass("android.net.Uri")
        act = _activity()
        intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + act.getPackageName()))
        act.startActivity(intent)
        return True
    except Exception:
        traceback.print_exc()
        return False


def install(apk_path: str) -> bool:
    """Hand the downloaded APK to Android's installer. Android always asks the user to confirm."""
    try:
        from jnius import autoclass
        Intent = autoclass("android.content.Intent")
        File = autoclass("java.io.File")
        FileProvider = autoclass("androidx.core.content.FileProvider")
        act = _activity()
        ctx = act.getApplicationContext()
        uri = FileProvider.getUriForFile(ctx, ctx.getPackageName() + ".provider", File(apk_path))
        intent = Intent(Intent.ACTION_VIEW)
        intent.setDataAndType(uri, APK_MIME)
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK)
        act.startActivity(intent)
        return True
    except Exception:
        traceback.print_exc()
        return False

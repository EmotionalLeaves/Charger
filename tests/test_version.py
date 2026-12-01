import version


def test_version_is_semver():
    parts = version.APP_VERSION.split(".")
    assert len(parts) == 3 and all(p.isdigit() for p in parts)

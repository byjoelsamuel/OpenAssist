"""Config loading and the env-var mechanism that keeps tokens out of the repo."""

import pytest

from openassist.config import Config, ConfigError, expand_env, load_config


def test_defaults_without_a_config_file(tmp_path, monkeypatch):
    monkeypatch.chdir(tmp_path)
    config = load_config()
    assert config.stt.engine == "faster-whisper"
    assert config.privacy.enforce_egress_guard is True


def test_missing_explicit_path_is_an_error():
    with pytest.raises(ConfigError, match="No config file"):
        load_config("/nonexistent/config.yaml")


def test_env_expansion_substitutes_a_token(monkeypatch):
    monkeypatch.setenv("TEST_TOKEN", "secret-value")
    assert expand_env("${ENV:TEST_TOKEN}") == "secret-value"
    assert expand_env({"token": "${ENV:TEST_TOKEN}"}) == {"token": "secret-value"}
    assert expand_env(["${ENV:TEST_TOKEN}"]) == ["secret-value"]


def test_unset_env_becomes_empty_not_an_error(monkeypatch):
    """A missing token must not stop the assistant starting."""
    monkeypatch.delenv("ABSENT_TOKEN", raising=False)
    assert expand_env("${ENV:ABSENT_TOKEN}") == ""


def test_token_is_read_from_environment_at_load(tmp_path, monkeypatch):
    monkeypatch.setenv("OPENASSIST_HA_TOKEN", "from-env")
    path = tmp_path / "config.yaml"
    path.write_text(
        "skills:\n"
        "  smarthome:\n"
        "    host: 192.168.1.40\n"
        "    token: ${ENV:OPENASSIST_HA_TOKEN}\n"
    )
    config = load_config(path)
    assert config.skill_options("smarthome")["token"] == "from-env"
    # The literal token never appears in the file itself.
    assert "from-env" not in path.read_text()


def test_unknown_keys_are_ignored(tmp_path):
    """A config from a newer version should still boot an older build."""
    path = tmp_path / "config.yaml"
    path.write_text("stt:\n  engine: vosk\n  some_future_option: 42\n")
    config = load_config(path)
    assert config.stt.engine == "vosk"


def test_malformed_yaml_is_reported_clearly(tmp_path):
    path = tmp_path / "config.yaml"
    path.write_text("stt:\n  engine: [unclosed\n")
    with pytest.raises(ConfigError, match="not valid YAML"):
        load_config(path)


def test_non_mapping_config_is_rejected(tmp_path):
    path = tmp_path / "config.yaml"
    path.write_text("- just\n- a\n- list\n")
    with pytest.raises(ConfigError, match="mapping"):
        load_config(path)


def test_skill_enabled_defaults_to_true():
    config = Config(skills={"music": {}})
    assert config.skill_enabled("music") is True
    assert config.skill_enabled("never_mentioned") is True


def test_skill_can_be_disabled():
    config = Config(skills={"music": {"enabled": False}})
    assert config.skill_enabled("music") is False


def test_dotenv_is_actually_read(tmp_path, monkeypatch):
    """.env.example told users to copy it to .env, but nothing read .env, so
    following the instructions still produced 'No Home Assistant token'."""
    monkeypatch.chdir(tmp_path)
    monkeypatch.delenv("OPENASSIST_HA_TOKEN", raising=False)
    (tmp_path / ".env").write_text(
        "# a comment\n\nOPENASSIST_HA_TOKEN=token-from-dotenv\n"
    )
    (tmp_path / "config.yaml").write_text(
        "skills:\n  smarthome:\n    token: ${ENV:OPENASSIST_HA_TOKEN}\n"
    )
    config = load_config(tmp_path / "config.yaml")
    assert config.skill_options("smarthome")["token"] == "token-from-dotenv"


def test_dotenv_does_not_override_a_real_environment_variable(tmp_path, monkeypatch):
    monkeypatch.chdir(tmp_path)
    monkeypatch.setenv("OPENASSIST_HA_TOKEN", "from-shell")
    (tmp_path / ".env").write_text("OPENASSIST_HA_TOKEN=from-file\n")
    from openassist.config import load_dotenv

    load_dotenv()
    import os

    assert os.environ["OPENASSIST_HA_TOKEN"] == "from-shell"


def test_dotenv_handles_quoted_values(tmp_path, monkeypatch):
    monkeypatch.chdir(tmp_path)
    monkeypatch.delenv("QUOTED_EXAMPLE", raising=False)
    (tmp_path / ".env").write_text('QUOTED_EXAMPLE="spaced value"\n')
    from openassist.config import load_dotenv

    assert load_dotenv()["QUOTED_EXAMPLE"] == "spaced value"

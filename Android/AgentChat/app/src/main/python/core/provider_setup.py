"""Interactive setup: device picker + provider picker (5 options)."""
import sys

from . import config, llm


def _ask(prompt, default=None):
    sys.stdout.write(prompt)
    sys.stdout.flush()
    try:
        value = input().strip()
    except (EOFError, KeyboardInterrupt):
        print()
        raise
    return value or default


def choose_device():
    """Ask where the agent runs. Returns 'terminal', 'pc' or 'phone'."""
    print()
    print("=" * 50)
    print("  Where do we run the agent?")
    print("=" * 50)
    print("  [1] Terminal (CLI)")
    print("  [2] PC / Desktop (web page)")
    print("  [3] Phone (Termux / mobile)")
    print("=" * 50)
    while True:
        choice = _ask("Choose [1/2/3]: ")
        if choice == "1":
            return "terminal"
        if choice == "2":
            return "pc"
        if choice == "3":
            return "phone"
        print("  Please choose 1, 2 or 3.")


def choose_provider():
    """Ask for an LLM provider. Returns a provider dict."""
    print()
    print("=" * 50)
    print("  Choose LLM provider:")
    print("=" * 50)
    print("  [1] OpenRouter   (openrouter.ai)")
    print("  [2] OpenAI       (api.openai.com)")
    print("  [3] Anthropic    (api.anthropic.com)")
    print("  [4] Ollama       (local)")
    print("  [5] Custom - enter your own URL and API key")
    print("=" * 50)

    while True:
        choice = _ask("Choose [1-5]: ")
        if choice in config.PRESETS:
            preset = config.PRESETS[choice]
            return _fill_preset(preset)
        print("  Please choose a number from 1 to 5.")


def _fill_preset(preset):
    """Collect key/model for a preset provider. Returns provider dict."""
    print()
    print("  Provider: %s" % preset["label"])
    print("  Base URL: %s" % preset["base_url"])

    if preset["name"] == "ollama":
        key = _ask("  API key (Enter for none): ") or ""
    else:
        key = _ask("  API key: ") or ""

    model = _ask("  Model (Enter for %s): " % preset["default_model"]) or preset["default_model"]

    if preset["name"] == "custom":
        base_url = _ask("  Base URL (e.g. https://my-server.uz/v1): ") or ""
        if not base_url:
            print("  Base URL is required.")
            return _fill_preset(preset)
        api_type = "openai-compatible"
    else:
        base_url = preset["base_url"]
        api_type = preset["api_type"]

    return {
        "name": preset["name"],
        "base_url": base_url.rstrip("/"),
        "api_key": key,
        "model": model,
        "api_type": api_type,
    }


def setup_provider(cfg):
    """Run provider setup, test the connection and save. Returns True on success."""
    provider = choose_provider()

    print()
    print("  Testing connection...")
    ok, msg = llm.test_connection(provider)
    if ok:
        print("  [OK] %s" % msg)
    else:
        print("  [FAIL] Connection failed: %s" % msg)
        retry = _ask("  Save anyway? [y/N]: ") or "n"
        if retry.lower() not in ("y", "yes"):
            print("  Aborted. Run again to reconfigure.")
            return False

    cfg["provider"] = provider
    config.save_config(cfg)
    print("  Saved to %s" % config.CONFIG_PATH)
    return True


def run_setup(cfg=None):
    """Full first-run setup: device + provider."""
    cfg = cfg or config.load_config()

    if not cfg.get("device"):
        cfg["device"] = choose_device()
        config.save_config(cfg)

    if not config.provider_configured(cfg):
        print("\nNo provider configured yet.")
        setup_provider(cfg)

    return cfg

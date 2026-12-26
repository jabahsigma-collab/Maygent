#!/usr/bin/env python3
"""Maygent entry point.

Usage:
  python run.py                 interactive: choose device + provider
  python run.py --device cli    run terminal interface
  python run.py --device web    run web interface
  python run.py --device phone  run web interface on 0.0.0.0
  python run.py --device telegram  run Telegram bot (needs token)
  python run.py --setup         force provider setup
  python run.py --skip-deps     skip the optional dependency prompt
"""
import sys

from core import config, provider_setup, deps
from interfaces import cli, web, telegram


def parse_args():
    args = {"device": None, "setup": False, "help": False, "skip_deps": False}
    argv = sys.argv[1:]
    i = 0
    while i < len(argv):
        a = argv[i]
        if a in ("--device", "-d") and i + 1 < len(argv):
            i += 1
            args["device"] = argv[i]
        elif a == "--setup":
            args["setup"] = True
        elif a == "--skip-deps":
            args["skip_deps"] = True
        elif a in ("--help", "-h"):
            args["help"] = True
        i += 1
    return args


def main():
    args = parse_args()
    if args["help"]:
        print(__doc__)
        return

    print("=" * 55)
    print("  Maygent - a Hermes-style AI agent")
    print("=" * 55)

    # Optional dependency check (English prompt).
    if not args["skip_deps"]:
        deps.ask_install()

    cfg = config.load_config()
    config.ensure_dirs()

    if args["device"]:
        if args["device"] in ("terminal", "cli", "t"):
            cfg["device"] = "terminal"
        elif args["device"] in ("pc", "desktop", "web", "w"):
            cfg["device"] = "pc"
        elif args["device"] in ("phone", "mobile", "p"):
            cfg["device"] = "phone"
        elif args["device"] in ("telegram", "tg", "bot"):
            cfg["device"] = "telegram"
        else:
            print("Unknown device: %s (use cli | web | phone | telegram)" % args["device"])
            return
        config.save_config(cfg)

    if args["setup"] or not config.provider_configured(cfg):
        print("Maygent setup")
        print()
        if not cfg.get("device"):
            cfg["device"] = provider_setup.choose_device()
            config.save_config(cfg)
        provider_setup.setup_provider(cfg)

    cfg = config.load_config()

    if not config.provider_configured(cfg):
        print("No provider configured. Run: python run.py --setup")
        return

    device = cfg.get("device") or "terminal"
    if device == "terminal":
        cli.run_cli(cfg)
    elif device in ("pc", "phone"):
        web.run_web(cfg)
    elif device == "telegram":
        telegram.run_telegram(cfg)
    else:
        print("Unknown device '%s'. Run: python run.py --setup" % device)


if __name__ == "__main__":
    main()

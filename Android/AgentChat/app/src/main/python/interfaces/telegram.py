"""Telegram bot integration (long polling, stdlib only).

Enable in config.json:
  features.telegram.enabled = true
  features.telegram.token   = "123456:ABC..."
Then run:
  python run.py --device telegram
"""
import json
import time
import urllib.error
import urllib.parse
import urllib.request

from core import cron
from core.agent import Agent


def _tg_request(token, method, params):
    url = "https://api.telegram.org/bot%s/%s" % (token, method)
    data = urllib.parse.urlencode(params).encode("utf-8")
    req = urllib.request.Request(url, data=data, method="POST")
    with urllib.request.urlopen(req, timeout=60) as resp:
        return json.loads(resp.read().decode("utf-8", "replace"))


def run_telegram(cfg):
    tg = cfg.get("features", {}).get("telegram", {}) or {}
    token = tg.get("token", "")
    if not token:
        print("Telegram token is not set.")
        print("Run: python run.py --setup  or edit config.json:")
        print('  features.telegram.enabled = true')
        print('  features.telegram.token = "123456:ABC..."')
        return

    agent = Agent(cfg)
    cron_thread, cron_stop = cron.start_scheduler(cfg, lambda: Agent(cfg))
    sessions = {}   # chat_id -> session_id
    offset = 0
    print("Telegram bot started. Waiting for messages... (Ctrl+C to stop)")

    try:
        while True:
            try:
                updates = _tg_request(token, "getUpdates", {
                    "offset": offset,
                    "timeout": 30,
                })
            except Exception as e:
                print("getUpdates error: %s" % e)
                time.sleep(3)
                continue

            for upd in updates.get("result", []):
                offset = upd.get("update_id", 0) + 1
                msg = upd.get("message") or upd.get("edited_message")
                if not msg:
                    continue
                chat_id = msg.get("chat", {}).get("id")
                text = (msg.get("text") or "").strip()
                if not chat_id or not text:
                    continue

                if chat_id not in sessions:
                    sessions[chat_id] = agent.new_session("Telegram %s" % chat_id)

                try:
                    answer = agent.chat(text, session_id=sessions[chat_id])
                except Exception as e:
                    answer = "Error: %s" % e

                try:
                    _tg_request(token, "sendMessage", {
                        "chat_id": chat_id,
                        "text": answer[:4000],
                    })
                except urllib.error.HTTPError as e:
                    err = e.read().decode("utf-8", "replace") if hasattr(e, "read") else ""
                    print("sendMessage error: %s %s" % (e.code, err[:200]))
                except Exception as e:
                    print("sendMessage error: %s" % e)
    except KeyboardInterrupt:
        print("\nStopping Telegram bot...")
        cron_stop.set()
        agent.close()

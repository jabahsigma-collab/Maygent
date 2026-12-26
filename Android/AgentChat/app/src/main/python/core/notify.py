"""Notifications: log, Telegram, Discord, Slack, WhatsApp (callmebot), email.

Config lives in config.json -> notifications.
"""
import json
import smtplib
import urllib.parse
import urllib.request

LOG_PATH = None


def _log_path():
    import os
    from . import config as _config
    global LOG_PATH
    if LOG_PATH is None:
        os.makedirs(os.path.join(_config.DATA_DIR, "logs"), exist_ok=True)
        LOG_PATH = os.path.join(_config.DATA_DIR, "logs", "notifications.log")
    return LOG_PATH


def send_notification(cfg, text):
    """Send a notification through the configured channel. Returns a status string."""
    n = cfg.get("notifications", {}) or {}
    channel = n.get("channel", "log")
    try:
        if channel == "telegram":
            return _send_telegram(cfg, n, text)
        if channel == "discord":
            return _send_webhook(n.get("discord_webhook", ""), text)
        if channel == "slack":
            return _send_webhook(n.get("slack_webhook", ""), text)
        if channel == "whatsapp":
            return _send_whatsapp(n.get("whatsapp_phone", ""), text)
        if channel == "email":
            return _send_email(n.get("email", {}), text)
        return _send_log(text)
    except Exception as e:
        return "notification failed (%s): %s" % (channel, e)


def _send_log(text):
    with open(_log_path(), "a", encoding="utf-8") as f:
        import time
        f.write("[%s] %s\n" % (time.strftime("%Y-%m-%d %H:%M:%S"), text))
    return "logged"


def _post(url, payload, headers=None):
    data = json.dumps(payload).encode("utf-8") if isinstance(payload, (dict, list)) else payload
    req = urllib.request.Request(
        url, data=data,
        headers=headers or {"Content-Type": "application/json"},
        method="POST",
    )
    with urllib.request.urlopen(req, timeout=30) as resp:
        return resp.read().decode("utf-8", "replace")


def _send_telegram(cfg, n, text):
    chat_id = n.get("telegram_chat_id", "")
    token = (cfg.get("features", {}).get("telegram", {}) or {}).get("token", "")
    if not token or not chat_id:
        return "telegram: token or chat_id missing"
    url = "https://api.telegram.org/bot%s/sendMessage" % token
    data = urllib.parse.urlencode({"chat_id": chat_id, "text": text[:4000]}).encode()
    _post(url, data, headers={"Content-Type": "application/x-www-form-urlencoded"})
    return "sent to telegram"


def _send_webhook(url, text):
    if not url:
        return "webhook url missing"
    _post(url, {"content": text})
    return "webhook sent"


def _send_whatsapp(phone, text):
    if not phone:
        return "whatsapp phone missing"
    url = "https://api.callmebot.com/text.php?phone=%s&text=%s" % (
        urllib.parse.quote(phone), urllib.parse.quote(text[:500])
    )
    with urllib.request.urlopen(url, timeout=30) as resp:
        resp.read()
    return "sent to whatsapp"


def _send_email(email_cfg, text):
    host = email_cfg.get("smtp_host", "")
    if not host:
        return "smtp host missing"
    msg = ("From: %s\r\nTo: %s\r\nSubject: Maygent\r\n\r\n%s"
           % (email_cfg.get("user", "maygent"),
              email_cfg.get("to", ""),
              text))
    server = smtplib.SMTP(host, int(email_cfg.get("smtp_port", 587)), timeout=20)
    server.ehlo()
    server.starttls()
    server.ehlo()
    if email_cfg.get("user"):
        server.login(email_cfg["user"], email_cfg.get("password", ""))
    server.sendmail(email_cfg.get("user", "maygent"), [email_cfg.get("to", "")], msg.encode("utf-8"))
    server.quit()
    return "email sent"

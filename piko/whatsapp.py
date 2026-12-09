"""Headless WhatsApp Web send. Scan QR once, then send with no Desktop window."""

from __future__ import annotations

from pathlib import Path
from urllib.parse import quote

from piko import config

_CHAT_READY = (
    '#pane-side, div[aria-label="Chat list"], div[data-testid="chat-list"], '
    '[data-testid="chat-list-search"]'
)
_COMPOSER = (
    'footer div[contenteditable="true"], '
    'div[contenteditable="true"][data-tab="10"], '
    'div[contenteditable="true"][role="textbox"]'
)
_SEND = (
    'button[aria-label="Send"], '
    'button[data-testid="send"], '
    'span[data-icon="send"]'
)


def profile_ready() -> bool:
    path = config.WHATSAPP_PROFILE
    return path.is_dir() and any(path.iterdir())


def login() -> str:
    """Open a visible browser, wait for QR scan, keep the session on disk."""
    from playwright.sync_api import sync_playwright

    config.WHATSAPP_PROFILE.mkdir(parents=True, exist_ok=True)
    print("Scan the WhatsApp QR code in the browser window.", flush=True)
    print("Leave this running until the chat list appears.", flush=True)
    with sync_playwright() as playwright:
        context = _launch(playwright, headless=False)
        page = context.pages[0] if context.pages else context.new_page()
        page.goto("https://web.whatsapp.com/", wait_until="domcontentloaded")
        page.wait_for_selector(_CHAT_READY, timeout=300_000)
        context.close()
    return f"WhatsApp session saved in {config.WHATSAPP_PROFILE}"


def send(phone: str, message: str) -> str:
    """Send quietly through the saved WhatsApp Web session."""
    if not profile_ready():
        return "WhatsApp not linked. Run: python -m piko whatsapp-login"
    text = message.strip()
    if not text:
        return "empty message"
    digits = "".join(ch for ch in phone if ch.isdigit())
    if not digits:
        return "bad phone number"

    from playwright.sync_api import TimeoutError as PlaywrightTimeout
    from playwright.sync_api import sync_playwright

    url = f"https://web.whatsapp.com/send?phone={digits}&text={quote(text)}"
    with sync_playwright() as playwright:
        context = _launch(playwright, headless=True)
        try:
            page = context.pages[0] if context.pages else context.new_page()
            page.goto(url, wait_until="domcontentloaded", timeout=90_000)
            try:
                page.wait_for_selector(_CHAT_READY, timeout=60_000)
            except PlaywrightTimeout:
                return "WhatsApp session expired. Run: python -m piko whatsapp-login"
            if _invalid_number(page):
                return "invalid WhatsApp number"
            try:
                page.wait_for_selector(_COMPOSER, timeout=60_000)
            except PlaywrightTimeout:
                if _invalid_number(page):
                    return "invalid WhatsApp number"
                return "chat did not open"
            page.wait_for_timeout(1200)
            if not _click_send(page):
                page.locator(_COMPOSER).first.click(timeout=5_000)
                page.keyboard.press("Enter")
            page.wait_for_timeout(1500)
            return "sent"
        finally:
            context.close()


def _launch(playwright, *, headless: bool):
    return playwright.chromium.launch_persistent_context(
        user_data_dir=str(config.WHATSAPP_PROFILE.resolve()),
        headless=headless,
        args=[
            "--disable-blink-features=AutomationControlled",
            "--no-sandbox",
        ],
        viewport={"width": 1280, "height": 900},
        user_agent=(
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 "
            "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
        ),
        locale="en-US",
    )


def _invalid_number(page) -> bool:
    body = page.locator("body").inner_text(timeout=2_000)
    needles = (
        "phone number shared via url is invalid",
        "invalid phone number",
        "not on whatsapp",
    )
    lower = body.lower()
    return any(n in lower for n in needles)


def _click_send(page) -> bool:
    for selector in _SEND.split(", "):
        button = page.locator(selector).first
        try:
            if button.count() == 0:
                continue
            button.click(timeout=5_000)
            return True
        except Exception:
            continue
    return False

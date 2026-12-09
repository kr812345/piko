"""Small window. Talk / hotkey for voice; type below to skip audio."""

from __future__ import annotations

import sys
import threading
import tkinter as tk

from piko import config, control, ear, loop, mic, mouth, warmup

# Align with shared/design-tokens (editorial-minimal).
BG = "#F5F5F7"
INK = "#29282E"
ACCENT = "#F45B36"
ACCENT_ACTIVE = "#E94B29"
MUTED = "#929197"
IDLE = f"{config.HOTKEY_LABEL} or Talk to listen · or type below"
LISTENING = f"Listening… press {config.HOTKEY_LABEL} or Talk again to send"


def main() -> None:
    if control.ready():
        print("piko is already running. Toggling listen.", flush=True)
        control.request_toggle()
        return

    root = tk.Tk()
    root.title("piko")
    root.geometry("380x580")
    root.configure(bg=BG)
    root.resizable(False, False)

    status = tk.StringVar(value="Starting…")
    listening = threading.Event()
    processing = threading.Event()
    stop = threading.Event()
    ready_flag = threading.Event()
    server_holder: dict = {}

    tk.Label(root, text="piko", bg=BG, fg=INK, font=("DejaVu Sans", 22, "bold")).pack(
        pady=(18, 4)
    )
    tk.Label(
        root,
        textvariable=status,
        bg=BG,
        fg=MUTED,
        font=("DejaVu Sans", 10),
        wraplength=320,
    ).pack()

    button = tk.Button(
        root,
        text="Talk",
        command=lambda: _toggle(
            root, button, send_btn, entry, status, log, listening, processing, stop
        ),
        bg=ACCENT,
        fg="white",
        activebackground=ACCENT_ACTIVE,
        activeforeground="white",
        relief="flat",
        font=("DejaVu Sans", 16, "bold"),
        width=12,
        height=2,
        cursor="hand2",
        state="disabled",
    )
    button.pack(pady=(16, 6))

    tk.Label(
        root,
        text=f"Global wake: {config.HOTKEY_LABEL}",
        bg=BG,
        fg=MUTED,
        font=("DejaVu Sans", 9),
    ).pack()

    log = tk.Text(
        root,
        bg="white",
        fg=INK,
        font=("DejaVu Sans", 11),
        relief="flat",
        wrap="word",
        height=10,
        padx=10,
        pady=8,
    )
    log.pack(fill="both", expand=True, padx=18, pady=(12, 8))
    log.configure(state="disabled")

    row = tk.Frame(root, bg=BG)
    row.pack(fill="x", padx=18, pady=(0, 18))
    entry = tk.Entry(
        row,
        font=("DejaVu Sans", 11),
        relief="flat",
        bg="white",
        fg=INK,
        insertbackground=INK,
    )
    entry.pack(side="left", fill="x", expand=True, ipady=8, padx=(0, 8))
    entry.configure(state="disabled")
    send_btn = tk.Button(
        row,
        text="Send",
        command=lambda: _send_text(
            root, button, send_btn, entry, status, log, listening, processing
        ),
        bg=INK,
        fg="white",
        activebackground="#1a1614",
        activeforeground="white",
        relief="flat",
        font=("DejaVu Sans", 11, "bold"),
        padx=12,
        cursor="hand2",
        state="disabled",
    )
    send_btn.pack(side="right")
    entry.bind(
        "<Return>",
        lambda _event: _send_text(
            root, button, send_btn, entry, status, log, listening, processing
        ),
    )

    def on_toggle() -> None:
        root.after(
            0,
            lambda: _toggle(
                root, button, send_btn, entry, status, log, listening, processing, stop
            ),
        )

    try:
        server_holder["server"] = control.start(on_toggle, ready_flag)
    except OSError as exc:
        print(f"control server failed: {exc}", file=sys.stderr)
        raise SystemExit(1) from exc

    def on_close():
        stop.set()
        listening.clear()
        server = server_holder.get("server")
        if server is not None:
            server.shutdown()
        root.destroy()

    root.protocol("WM_DELETE_WINDOW", on_close)

    def warm() -> None:
        try:
            _say(root, status, "Warming models…")
            warmup.run()
        except Exception as exc:
            _write(root, log, "error", f"warmup: {exc}")
        ready_flag.set()
        root.after(0, lambda: _idle(button, send_btn, entry, status))

    threading.Thread(target=warm, daemon=True).start()
    root.mainloop()


def _toggle(root, button, send_btn, entry, status, log, listening, processing, stop) -> None:
    if processing.is_set():
        return
    if listening.is_set():
        stop.set()
        return

    listening.set()
    stop.clear()
    _bring_front(root)
    button.configure(text="Send", state="normal")
    send_btn.configure(state="disabled")
    entry.configure(state="disabled")
    status.set(LISTENING)
    threading.Thread(
        target=_turn,
        args=(root, button, send_btn, entry, status, log, listening, processing, stop),
        daemon=True,
    ).start()


def _send_text(root, button, send_btn, entry, status, log, listening, processing) -> None:
    if processing.is_set() or listening.is_set():
        return
    text = entry.get().strip()
    if not text:
        return
    entry.delete(0, "end")
    processing.set()
    button.configure(state="disabled")
    send_btn.configure(state="disabled")
    entry.configure(state="disabled")
    status.set("Thinking")
    threading.Thread(
        target=_text_turn,
        args=(root, button, send_btn, entry, status, log, processing, text),
        daemon=True,
    ).start()


def _text_turn(root, button, send_btn, entry, status, log, processing, text: str) -> None:
    try:
        _write(root, log, "you", text)
        spoken = loop.turn(text)
        _write(root, log, "piko", spoken)
    except Exception as exc:
        _write(root, log, "error", str(exc))
    finally:
        processing.clear()
        root.after(0, lambda: _idle(button, send_btn, entry, status))


def _turn(root, button, send_btn, entry, status, log, listening, processing, stop) -> None:
    try:
        path = mic.record_until_stop(stop)
        listening.clear()
        processing.set()
        root.after(0, lambda: button.configure(text="Talk", state="disabled"))
        _say(root, status, "Transcribing")
        heard = ear.transcribe(path)
        _say(root, status, "Thinking")
        if not heard:
            spoken = "I didn't catch that."
        else:
            _write(root, log, "you", heard)
            spoken = loop.turn(heard)
        _write(root, log, "piko", spoken)
        _say(root, status, "Speaking")
        mouth.speak(spoken)
    except Exception as exc:
        _write(root, log, "error", str(exc))
    finally:
        listening.clear()
        processing.clear()
        stop.clear()
        root.after(0, lambda: _idle(button, send_btn, entry, status))


def _idle(button, send_btn, entry, status) -> None:
    button.configure(text="Talk", state="normal")
    send_btn.configure(state="normal")
    entry.configure(state="normal")
    status.set(IDLE)


def _bring_front(root) -> None:
    try:
        root.deiconify()
        root.lift()
        root.attributes("-topmost", True)
        root.after(200, lambda: root.attributes("-topmost", False))
        root.focus_force()
    except tk.TclError:
        return


def _say(root, status, text: str) -> None:
    root.after(0, lambda: status.set(text))


def _write(root, log, who: str, text: str) -> None:
    def append():
        log.configure(state="normal")
        log.insert("end", f"{who}\n{text}\n\n")
        log.see("end")
        log.configure(state="disabled")

    root.after(0, append)

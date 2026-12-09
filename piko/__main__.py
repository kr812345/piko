"""python -m piko                 window with a Talk button
python -m piko cli             Enter to start, Enter to send
python -m piko text "..."      brain and hands only
python -m piko check           speak, hear, and answer without a microphone
python -m piko whatsapp-login  scan QR once for headless WhatsApp send
python -m piko install-hotkey  put Ctrl+Alt+Space helper in Windows Startup
python -m piko hotkey          start the Windows wake helper now
"""

import sys

from piko.loop import check, turn, voice


def main() -> None:
    if len(sys.argv) >= 3 and sys.argv[1] == "text":
        print(turn(" ".join(sys.argv[2:])))
        return
    if len(sys.argv) == 2 and sys.argv[1] == "check":
        check()
        return
    if len(sys.argv) == 2 and sys.argv[1] == "cli":
        voice()
        return
    if len(sys.argv) == 2 and sys.argv[1] == "whatsapp-login":
        from piko import whatsapp

        print(whatsapp.login())
        return
    if len(sys.argv) == 2 and sys.argv[1] == "install-hotkey":
        from piko import hotkey

        print(hotkey.install())
        return
    if len(sys.argv) == 2 and sys.argv[1] == "hotkey":
        from piko import hotkey

        print(hotkey.run())
        return
    if len(sys.argv) == 1:
        from piko.ui import main as ui_main

        ui_main()
        return
    print(
        "usage: python -m piko [cli | text <message> | check | whatsapp-login | "
        "install-hotkey | hotkey]",
        file=sys.stderr,
    )
    raise SystemExit(2)


if __name__ == "__main__":
    main()

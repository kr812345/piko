"""The only ordered pipeline. Voice in, one tool hop, voice out."""

from piko import brain, config, ear, hands, mic, mouth


SYSTEM = (
    "/no_think "
    "You are piko, a local voice assistant. "
    "Reply in one or two short spoken sentences. "
    "Call a tool only when it is required. Call at most one tool. "
    "When the user wants to WhatsApp, text, or message someone, call whatsapp."
)


def voice() -> None:
    while True:
        try:
            heard = ear.transcribe(mic.record())
        except KeyboardInterrupt:
            print()
            return
        if not heard:
            mouth.speak("I didn't catch that.")
            continue
        print(f"you: {heard}")
        spoken = turn(heard)
        print(f"piko: {spoken}")
        mouth.speak(spoken)


def check() -> None:
    """Closed loop with no microphone: Piper speaks, Whisper hears, the brain answers."""
    prompt = "What time is it?"
    heard_path = mouth.synthesize_to(prompt, config.DATA / "check_prompt.wav")
    heard = ear.transcribe(heard_path)
    print(f"heard: {heard}")
    spoken = turn(heard)
    print(f"piko: {spoken}")
    mouth.speak(spoken)


def turn(text: str) -> str:
    messages = [
        {"role": "system", "content": SYSTEM},
        {"role": "user", "content": text},
    ]
    first = brain.reply(messages, hands.schemas())
    if not first.tool:
        return first.text or "I have nothing to say."
    result = hands.run(first.tool, first.args)
    messages.append(
        {"role": "assistant", "content": first.text, "tool_calls": [first.call]}
    )
    messages.append({"role": "tool", "tool_name": first.tool, "content": result})
    second = brain.reply(messages, hands.schemas())
    return second.text or result

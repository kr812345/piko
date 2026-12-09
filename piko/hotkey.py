"""Install / start the Windows Ctrl+Alt+Space wake helper."""

from __future__ import annotations

import subprocess
from pathlib import Path

from piko import config

SCRIPT = config.ROOT / "scripts" / "piko_hotkey.ps1"
WIN_INSTALL_DIR = Path("piko")  # under LOCALAPPDATA on Windows


def install() -> str:
    """Copy helper onto the Windows filesystem and add a Startup launcher."""
    if not SCRIPT.exists():
        raise SystemExit(f"missing {SCRIPT}")
    distro = _distro()
    piko_dir = config.ROOT.as_posix()
    win_script = _install_windows_copy()
    ps = f"""
$startup = [Environment]::GetFolderPath('Startup')
$path = Join-Path $startup 'piko-hotkey.cmd'
$script = '{win_script}'
$distro = '{distro}'
$pikoDir = '{piko_dir}'
$lines = @(
  '@echo off',
  ('powershell.exe -NoProfile -WindowStyle Hidden -ExecutionPolicy Bypass -File "' + $script + '" -Distro "' + $distro + '" -PikoDir "' + $pikoDir + '"')
)
Set-Content -Path $path -Value $lines -Encoding ASCII
Write-Output $path
Write-Output $script
"""
    completed = subprocess.run(
        ["powershell.exe", "-NoProfile", "-Command", ps],
        check=False,
        capture_output=True,
        text=True,
        timeout=30,
    )
    if completed.returncode != 0:
        err = (completed.stderr or completed.stdout or "install failed").strip()
        raise SystemExit(err)
    lines = [line.strip() for line in (completed.stdout or "").splitlines() if line.strip()]
    startup = lines[0] if lines else "Startup\\piko-hotkey.cmd"
    return (
        f"Installed wake hotkey launcher: {startup}\n"
        f"Helper script: {win_script}\n"
        "Run: python -m piko hotkey  (or sign out/in)"
    )


def run() -> str:
    """Start the hotkey helper now (keeps running)."""
    if not SCRIPT.exists():
        raise SystemExit(f"missing {SCRIPT}")
    win_script = _install_windows_copy()
    distro = _distro()
    piko_dir = config.ROOT.as_posix()
    log_path = _localappdata_join("piko", "hotkey.log")
    # Kill any previous helper so we don't stack broken instances.
    subprocess.run(
        [
            "powershell.exe",
            "-NoProfile",
            "-Command",
            "Get-CimInstance Win32_Process | "
            "Where-Object { $_.CommandLine -match 'piko_hotkey\\.ps1' } | "
            "ForEach-Object { Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue }",
        ],
        check=False,
        capture_output=True,
        text=True,
        timeout=20,
    )
    subprocess.Popen(
        [
            "powershell.exe",
            "-NoProfile",
            "-ExecutionPolicy",
            "Bypass",
            "-File",
            win_script,
            "-Distro",
            distro,
            "-PikoDir",
            piko_dir,
            "-LogPath",
            log_path,
        ],
        stdout=subprocess.DEVNULL,
        stderr=subprocess.DEVNULL,
        start_new_session=True,
    )
    return (
        f"Started Windows hotkey helper ({config.HOTKEY_LABEL}).\n"
        f"Log: {log_path}"
    )


def _install_windows_copy() -> str:
    """Copy the ps1 into %LOCALAPPDATA%\\piko so Startup does not depend on \\\\wsl.localhost."""
    win_src = _wslpath(SCRIPT).replace("'", "''")
    ps = f"""
$dir = Join-Path $env:LOCALAPPDATA 'piko'
New-Item -ItemType Directory -Force -Path $dir | Out-Null
$dest = Join-Path $dir 'piko_hotkey.ps1'
Copy-Item -Force '{win_src}' $dest
Write-Output $dest
"""
    completed = subprocess.run(
        ["powershell.exe", "-NoProfile", "-Command", ps],
        check=True,
        capture_output=True,
        text=True,
        timeout=30,
    )
    dest = (completed.stdout or "").strip().splitlines()[-1].strip()
    if not dest:
        raise SystemExit("failed to copy hotkey script to Windows")
    return dest


def _localappdata_join(*parts: str) -> str:
    joined = "\\".join(parts)
    completed = subprocess.run(
        [
            "powershell.exe",
            "-NoProfile",
            "-Command",
            f"Join-Path $env:LOCALAPPDATA '{joined}'",
        ],
        check=True,
        capture_output=True,
        text=True,
        timeout=10,
    )
    return completed.stdout.strip()


def _wslpath(path: Path) -> str:
    try:
        completed = subprocess.run(
            ["wslpath", "-w", str(path)],
            check=True,
            capture_output=True,
            text=True,
            timeout=5,
        )
        return completed.stdout.strip()
    except Exception:
        return str(path)


def _distro() -> str:
    try:
        completed = subprocess.run(
            ["wsl.exe", "-l", "-q"],
            check=True,
            capture_output=True,
            timeout=10,
        )
        text = completed.stdout.decode("utf-16-le", errors="ignore")
        for line in text.splitlines():
            name = line.strip().strip("\0").strip()
            if name:
                return name
    except Exception:
        pass
    return "Ubuntu"

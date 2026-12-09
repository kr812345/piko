# Global Ctrl+Alt+Space wake hotkey for piko (WSL voice agent).
param(
    [string]$Distro = "Ubuntu",
    [string]$PikoDir = "/home/krishna/Documents/Code/piko",
    [string]$ControlUrl = "http://127.0.0.1:18765",
    [int]$ReadyTimeoutSec = 120,
    [string]$LogPath = ""
)

$ErrorActionPreference = "Stop"
if (-not $LogPath) {
    $LogPath = Join-Path $env:LOCALAPPDATA "piko\hotkey.log"
}
New-Item -ItemType Directory -Force -Path (Split-Path $LogPath) | Out-Null

function Write-Log([string]$Message) {
    $line = "{0} {1}" -f (Get-Date -Format "yyyy-MM-dd HH:mm:ss"), $Message
    Add-Content -Path $LogPath -Value $line
    Write-Host $line
}

# Windows PowerShell 5.1 Add-Type uses an older C# compiler — no ?. or newer syntax.
Add-Type @"
using System;
using System.Runtime.InteropServices;
using System.Windows.Forms;

public sealed class PikoHotkeyForm : Form {
  public const int WM_HOTKEY = 0x0312;
  public const int HOTKEY_ID = 0x70C0;
  public const uint MOD_ALT = 0x0001;
  public const uint MOD_CONTROL = 0x0002;
  public const uint VK_SPACE = 0x20;

  [DllImport("user32.dll", SetLastError = true)]
  public static extern bool RegisterHotKey(IntPtr hWnd, int id, uint fsModifiers, uint vk);

  [DllImport("user32.dll", SetLastError = true)]
  public static extern bool UnregisterHotKey(IntPtr hWnd, int id);

  public event EventHandler HotkeyPressed;

  public PikoHotkeyForm() {
    this.ShowInTaskbar = false;
    this.FormBorderStyle = FormBorderStyle.FixedToolWindow;
    this.Opacity = 0;
    this.Width = 0;
    this.Height = 0;
    this.Text = "piko-hotkey";
  }

  protected override void OnHandleCreated(EventArgs e) {
    base.OnHandleCreated(e);
    uint mods = MOD_CONTROL | MOD_ALT;
    if (!RegisterHotKey(this.Handle, HOTKEY_ID, mods, VK_SPACE)) {
      throw new InvalidOperationException("RegisterHotKey failed for Ctrl+Alt+Space");
    }
  }

  protected override void OnFormClosed(FormClosedEventArgs e) {
    UnregisterHotKey(this.Handle, HOTKEY_ID);
    base.OnFormClosed(e);
  }

  protected override void WndProc(ref Message m) {
    if (m.Msg == WM_HOTKEY && m.WParam.ToInt32() == HOTKEY_ID) {
      EventHandler handler = HotkeyPressed;
      if (handler != null) {
        handler(this, EventArgs.Empty);
      }
    }
    base.WndProc(ref m);
  }

  protected override void SetVisibleCore(bool value) {
    // Keep a real HWND for RegisterHotKey, but never show a window.
    base.SetVisibleCore(false);
  }
}
"@ -ReferencedAssemblies System.Windows.Forms

function Test-PikoReady {
    try {
        $response = Invoke-WebRequest -Uri "$ControlUrl/ready" -UseBasicParsing -TimeoutSec 2
        return $response.StatusCode -eq 200
    } catch {
        return $false
    }
}

function Send-PikoToggle {
    Invoke-WebRequest -Uri "$ControlUrl/toggle-listen" -Method POST -UseBasicParsing -TimeoutSec 5 | Out-Null
}

function Start-Piko {
    $bash = "cd '$PikoDir' && export DISPLAY=:0 && exec .venv/bin/python -m piko"
    Write-Log "Starting piko via wsl -d $Distro"
    Start-Process -FilePath "wsl.exe" -ArgumentList @("-d", $Distro, "-e", "bash", "-lc", $bash) -WindowStyle Hidden | Out-Null
}

function Invoke-PikoWake {
    try {
        Write-Log "Hotkey pressed"
        if (-not (Test-PikoReady)) {
            Write-Log "piko not ready; launching"
            Start-Piko
            $deadline = (Get-Date).AddSeconds($ReadyTimeoutSec)
            while ((Get-Date) -lt $deadline) {
                if (Test-PikoReady) { break }
                Start-Sleep -Milliseconds 500
            }
            if (-not (Test-PikoReady)) {
                Write-Log "piko did not become ready in time"
                return
            }
            Write-Log "piko ready"
        }
        Send-PikoToggle
        Write-Log "toggle-listen sent"
    } catch {
        Write-Log ("wake failed: " + $_.Exception.Message)
    }
}

Write-Log "Starting piko hotkey helper"
$form = New-Object PikoHotkeyForm
$form.add_HotkeyPressed({ Invoke-PikoWake })
# Force handle creation / RegisterHotKey before entering the message loop.
$handle = $form.Handle
Write-Log ("Registered Ctrl+Alt+Space on HWND " + $handle)
try {
    [System.Windows.Forms.Application]::Run($form)
} catch {
    Write-Log ("helper crashed: " + $_.Exception.Message)
    throw
}

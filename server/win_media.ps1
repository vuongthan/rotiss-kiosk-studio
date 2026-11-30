$ErrorActionPreference = "SilentlyContinue"
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
[Console]::InputEncoding = [System.Text.Encoding]::UTF8

Add-Type -AssemblyName System.Runtime.WindowsRuntime

$volCode = @"
using System;
using System.Runtime.InteropServices;

[Guid("5CDF2C82-841E-4546-9722-0CF74078229A"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
interface IAudioEndpointVolume {
    int RegisterControlChangeNotify(IntPtr pNotify);
    int UnregisterControlChangeNotify(IntPtr pNotify);
    int GetChannelCount(out uint pnChannelCount);
    int SetMasterVolumeLevel(float fLevelDB, Guid pguidEventContext);
    int SetMasterVolumeLevelScalar(float fLevel, Guid pguidEventContext);
    int GetMasterVolumeLevel(out float pfLevelDB);
    int GetMasterVolumeLevelScalar(out float pfLevel);
    int SetChannelVolumeLevel(uint nChannel, float fLevelDB, Guid pguidEventContext);
    int SetChannelVolumeLevelScalar(uint nChannel, float fLevel, Guid pguidEventContext);
    int GetChannelVolumeLevel(uint nChannel, out float pfLevelDB);
    int GetChannelVolumeLevelScalar(uint nChannel, out float pfLevel);
    int SetMute([MarshalAs(UnmanagedType.Bool)] bool bMute, Guid pguidEventContext);
    int GetMute(out bool pbMute);
    int GetVolumeStepInfo(out uint pnStep, out uint pnStepCount);
    int VolumeStepUp(Guid pguidEventContext);
    int VolumeStepDown(Guid pguidEventContext);
    int QueryHardwareSupport(out uint pdwHardwareSupportMask);
    int GetVolumeRange(out float pflMindB, out float pflMaxdB, out float pflIncrementdB);
}

[Guid("D666063F-1587-4E43-81F1-B948E807363F"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
interface IMMDevice {
    int Activate(ref Guid iid, int dwClsCtx, IntPtr pActivationParams, [MarshalAs(UnmanagedType.IUnknown)] out object ppInterface);
}

[Guid("A95664D2-9614-4F35-A746-DE8DB63617E6"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
interface IMMDeviceEnumerator {
    int EnumAudioEndpoints(int dataFlow, int dwStateMask, out IntPtr ppDevices);
    int GetDefaultAudioEndpoint(int dataFlow, int role, out IMMDevice ppEndpoint);
}

[ComImport, Guid("BCDE0395-E52F-467C-8E3D-C4579291692E")]
class MMDeviceEnumeratorComObject { }

public class WinAudioCtrl {
    private static IAudioEndpointVolume GetEndpoint() {
        var enumerator = new MMDeviceEnumeratorComObject() as IMMDeviceEnumerator;
        IMMDevice dev;
        enumerator.GetDefaultAudioEndpoint(0, 1, out dev);
        var iid = typeof(IAudioEndpointVolume).GUID;
        object o;
        dev.Activate(ref iid, 23, IntPtr.Zero, out o);
        return (IAudioEndpointVolume)o;
    }

    public static int GetVolume() {
        try {
            float v = 0;
            GetEndpoint().GetMasterVolumeLevelScalar(out v);
            return (int)Math.Round(v * 100);
        } catch { return -1; }
    }

    public static bool GetMute() {
        try {
            bool m = false;
            GetEndpoint().GetMute(out m);
            return m;
        } catch { return false; }
    }

    public static void SetVolume(int pct) {
        try {
            if (pct < 0) pct = 0;
            if (pct > 100) pct = 100;
            GetEndpoint().SetMasterVolumeLevelScalar(pct / 100.0f, Guid.Empty);
        } catch { }
    }

    public static void StepVolume(int delta) {
        int cur = GetVolume();
        if (cur >= 0) SetVolume(cur + delta);
    }

    public static void ToggleMute() {
        try {
            var ep = GetEndpoint();
            bool m = false;
            ep.GetMute(out m);
            ep.SetMute(!m, Guid.Empty);
        } catch { }
    }

    [DllImport("user32.dll")]
    private static extern void keybd_event(byte bVk, byte bScan, uint dwFlags, UIntPtr dwExtraInfo);

    public static void SendMediaKey(byte vk) {
        try {
            keybd_event(vk, 0, 0, UIntPtr.Zero);
            keybd_event(vk, 0, 2, UIntPtr.Zero);
        } catch { }
    }
}
"@
Add-Type -TypeDefinition $volCode -Language CSharp

$asTaskGeneric = ([System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object {
    $_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 -and $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1'
})[0]

function Await-WinRt($WinRtTask, $ResultType) {
    $asTask = $asTaskGeneric.MakeGenericMethod($ResultType)
    $netTask = $asTask.Invoke($null, @($WinRtTask))
    $netTask.Wait(-1) | Out-Null
    return $netTask.Result
}

[Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager, Windows.Media.Control, ContentType=WindowsRuntime] | Out-Null
[Windows.Storage.Streams.DataReader, Windows.Storage.Streams, ContentType=WindowsRuntime] | Out-Null

$mgr = Await-WinRt ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager]::RequestAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager])

$lastThumbKey = ""
$lastThumbB64 = ""

function Read-MediaState {
    $title = ""
    $artist = ""
    $album = ""
    $app = ""
    $status = "Stopped"
    $thumbB64 = ""
    $thumbHash = ""

    try {
        $s = $mgr.GetCurrentSession()
        if ($null -eq $s) {
            $sessions = $mgr.GetSessions()
            if ($sessions -and $sessions.Count -gt 0) { $s = $sessions[0] }
        }
        if ($null -ne $s) {
            $app = [string]$s.SourceAppUserModelId
            try {
                $pb = $s.GetPlaybackInfo()
                if ($pb) { $status = [string]$pb.PlaybackStatus }
            } catch {}
            $props = Await-WinRt ($s.TryGetMediaPropertiesAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionMediaProperties])
            if ($props) {
                $title = [string]$props.Title
                $artist = [string]$props.Artist
                $album = [string]$props.AlbumTitle
                $key = "$app|$title|$artist"
                if ($key -ne $script:lastThumbKey -or [string]::IsNullOrEmpty($script:lastThumbB64)) {
                    $script:lastThumbKey = $key
                    $script:lastThumbB64 = ""
                    if ($props.Thumbnail) {
                        try {
                            $stream = Await-WinRt ($props.Thumbnail.OpenReadAsync()) ([Windows.Storage.Streams.IRandomAccessStreamWithContentType])
                            if ($stream) {
                                $inStream = $stream.GetInputStreamAt(0)
                                $netStream = [System.IO.WindowsRuntimeStreamExtensions]::AsStreamForRead($inStream)
                                $ms = New-Object System.IO.MemoryStream
                                $netStream.CopyTo($ms)
                                $bytes = $ms.ToArray()
                                if ($bytes.Length -gt 0) {
                                    $script:lastThumbB64 = [Convert]::ToBase64String($bytes)
                                }
                                $ms.Dispose()
                                $netStream.Dispose()
                                $inStream.Dispose()
                                $stream.Dispose()
                            }
                        } catch {}
                    }
                }
                $thumbB64 = $script:lastThumbB64
                if ($thumbB64) {
                    $thumbHash = [string]($script:lastThumbKey.GetHashCode())
                }
            }
        }
    } catch {}

    $vol = [WinAudioCtrl]::GetVolume()
    $muted = [WinAudioCtrl]::GetMute()

    $obj = [ordered]@{
        title     = $title
        artist    = $artist
        album     = $album
        app       = $app
        status    = $status
        volume    = $vol
        muted     = $muted
        thumbHash = $thumbHash
        thumbB64  = $thumbB64
    }
    return ($obj | ConvertTo-Json -Compress)
}

Write-Output "READY"
[Console]::Out.Flush()

while ($null -ne ($line = [Console]::In.ReadLine())) {
    $cmd = $line.Trim()
    if ($cmd -eq "quit") { break }
    try {
        if ($cmd -eq "play_pause" -or $cmd -eq "next" -or $cmd -eq "prev") {
            $s = $mgr.GetCurrentSession()
            if ($null -eq $s) {
                $sessions = $mgr.GetSessions()
                if ($sessions -and $sessions.Count -gt 0) { $s = $sessions[0] }
            }
            $handled = $false
            if ($null -ne $s) {
                if ($cmd -eq "play_pause") {
                    $curStatus = ""
                    try { $curStatus = [string]$s.GetPlaybackInfo().PlaybackStatus } catch {}
                    if ($curStatus -eq "Playing") {
                        $handled = Await-WinRt ($s.TryPauseAsync()) ([bool])
                    } else {
                        $handled = Await-WinRt ($s.TryPlayAsync()) ([bool])
                    }
                    if (-not $handled) {
                        $handled = Await-WinRt ($s.TryTogglePlayPauseAsync()) ([bool])
                    }
                } elseif ($cmd -eq "next") {
                    $handled = Await-WinRt ($s.TrySkipNextAsync()) ([bool])
                } elseif ($cmd -eq "prev") {
                    $handled = Await-WinRt ($s.TrySkipPreviousAsync()) ([bool])
                }
            }
            if (-not $handled) {
                if ($cmd -eq "play_pause") { [WinAudioCtrl]::SendMediaKey(0xB3) }
                elseif ($cmd -eq "next") { [WinAudioCtrl]::SendMediaKey(0xB0) }
                elseif ($cmd -eq "prev") { [WinAudioCtrl]::SendMediaKey(0xB1) }
            }
            Start-Sleep -Milliseconds 120
        } elseif ($cmd -eq "vol_up") {
            [WinAudioCtrl]::StepVolume(4)
        } elseif ($cmd -eq "vol_down") {
            [WinAudioCtrl]::StepVolume(-4)
        } elseif ($cmd -eq "mute") {
            [WinAudioCtrl]::ToggleMute()
        } elseif ($cmd.StartsWith("vol_set:")) {
            $val = [int]$cmd.Substring(8)
            [WinAudioCtrl]::SetVolume($val)
        }
    } catch {}
    $out = Read-MediaState
    Write-Output $out
    [Console]::Out.Flush()
}

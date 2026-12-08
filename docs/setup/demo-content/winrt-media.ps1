<#
.SYNOPSIS
  Offline media helpers for the demo content (TT-042), using only the Windows built-in WinRT media stack
  (no downloads, no extra tools):
    -Mp3   <in.wav> <out.mp3>                       transcode WAV to MP3
    -Video <out.mp4> <audio.wav|''> <seconds> <img1.png> [img2.png ...]   slideshow MP4 (each image <seconds>)
#>
param(
    [switch]$Mp3,
    [switch]$Video,
    [Parameter(ValueFromRemainingArguments = $true)][string[]]$Rest
)
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Runtime.WindowsRuntime
$asTaskGeneric = ([System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object {
    $_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 -and $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1' })[0]
$asTaskProgress = ([System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object {
    $_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 -and $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperationWithProgress`2' })[0]
$asTaskActionProgress = ([System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object {
    $_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 -and $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncActionWithProgress`1' })[0]
$asTaskAction = ([System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object {
    $_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 -and $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncAction' })[0]
function Wait-Op($op, [Type]$result) {
    $t = $asTaskGeneric.MakeGenericMethod($result).Invoke($null, @($op)); $t.Wait(-1) | Out-Null; $t.Result
}
function Wait-OpProgress($op, [Type]$result, [Type]$progress) {
    $t = $asTaskProgress.MakeGenericMethod($result, $progress).Invoke($null, @($op)); $t.Wait(-1) | Out-Null; $t.Result
}
function Wait-ActionProgress($op, [Type]$progress) {
    $t = $asTaskActionProgress.MakeGenericMethod($progress).Invoke($null, @($op)); $t.Wait(-1) | Out-Null
}
function Wait-Action($op) { $t = $asTaskAction.Invoke($null, @($op)); $t.Wait(-1) | Out-Null }

[Windows.Storage.StorageFile, Windows.Storage, ContentType = WindowsRuntime] | Out-Null
[Windows.Storage.StorageFolder, Windows.Storage, ContentType = WindowsRuntime] | Out-Null
[Windows.Media.MediaProperties.MediaEncodingProfile, Windows.Media, ContentType = WindowsRuntime] | Out-Null
[Windows.Media.Transcoding.MediaTranscoder, Windows.Media, ContentType = WindowsRuntime] | Out-Null
[Windows.Media.Editing.MediaComposition, Windows.Media.Editing, ContentType = WindowsRuntime] | Out-Null

function Get-File([string]$path) { Wait-Op ([Windows.Storage.StorageFile]::GetFileFromPathAsync((Resolve-Path $path).Path)) ([Windows.Storage.StorageFile]) }
function New-OutFile([string]$path) {
    $full = [System.IO.Path]::GetFullPath($path)
    $folder = Wait-Op ([Windows.Storage.StorageFolder]::GetFolderFromPathAsync([System.IO.Path]::GetDirectoryName($full))) ([Windows.Storage.StorageFolder])
    Wait-Op ($folder.CreateFileAsync([System.IO.Path]::GetFileName($full), [Windows.Storage.CreationCollisionOption]::ReplaceExisting)) ([Windows.Storage.StorageFile])
}

if ($Mp3) {
    $src = Get-File $Rest[0]; $dst = New-OutFile $Rest[1]
    $profile = [Windows.Media.MediaProperties.MediaEncodingProfile]::CreateMp3([Windows.Media.MediaProperties.AudioEncodingQuality]::Medium)
    $tc = New-Object Windows.Media.Transcoding.MediaTranscoder
    $prep = Wait-Op ($tc.PrepareFileTranscodeAsync($src, $dst, $profile)) ([Windows.Media.Transcoding.PrepareTranscodeResult])
    if (-not $prep.CanTranscode) { throw "cannot transcode: $($prep.FailureReason)" }
    Wait-ActionProgress ($prep.TranscodeAsync()) ([double])
    "mp3 ok $($Rest[1])"
}
elseif ($Video) {
    $out = $Rest[0]; $audio = $Rest[1]; $secs = [double]$Rest[2]; $imgs = $Rest[3..($Rest.Count - 1)]
    $comp = New-Object Windows.Media.Editing.MediaComposition
    foreach ($img in $imgs) {
        $f = Get-File $img
        $clip = Wait-Op ([Windows.Media.Editing.MediaClip]::CreateFromImageFileAsync($f, [TimeSpan]::FromSeconds($secs))) ([Windows.Media.Editing.MediaClip])
        [System.Collections.Generic.ICollection[Windows.Media.Editing.MediaClip]].GetMethod('Add').Invoke($comp.Clips, @($clip)) | Out-Null
    }
    if ($audio) {
        $af = Get-File $audio
        $track = Wait-Op ([Windows.Media.Editing.BackgroundAudioTrack]::CreateFromFileAsync($af)) ([Windows.Media.Editing.BackgroundAudioTrack])
        [System.Collections.Generic.ICollection[Windows.Media.Editing.BackgroundAudioTrack]].GetMethod('Add').Invoke($comp.BackgroundAudioTracks, @($track)) | Out-Null
    }
    $dst = New-OutFile $out
    $profile = [Windows.Media.MediaProperties.MediaEncodingProfile]::CreateMp4([Windows.Media.MediaProperties.VideoEncodingQuality]::HD720p)
    # Slides barely move: 900 kbit/s keeps a 60 s video near 7 MB (upload limits: main 50 MB, preview 10 MB).
    $profile.Video.Bitrate = 900000
    $r = Wait-OpProgress ($comp.RenderToFileAsync($dst, [Windows.Media.Editing.MediaTrimmingPreference]::Precise, $profile)) ([Windows.Media.Transcoding.TranscodeFailureReason]) ([double])
    "video $r $out"
}

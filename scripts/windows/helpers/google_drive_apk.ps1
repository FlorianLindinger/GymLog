function Get-GoogleDriveSettingsPath {
    return Join-Path ([IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../../..'))) '.tools/google-drive-folder.txt'
}

function New-GoogleDriveFolderDialog {
    Add-Type -AssemblyName System.Windows.Forms
    return New-Object System.Windows.Forms.FolderBrowserDialog
}

function Test-PathIsDriveRoot([string]$Folder) {
    $full = [IO.Path]::GetFullPath($Folder)
    return $full -eq [IO.Path]::GetPathRoot($full)
}

# Google Drive for desktop mounts a virtual drive (usually G:) whose root only lists "My Drive",
# "Other computers" and similar entries. Files cannot be created there, so it is never a valid target.
function Test-GoogleDriveVirtualRoot([string]$Folder) {
    if (-not $Folder -or -not (Test-Path -LiteralPath $Folder -PathType Container)) { return $false }
    if (-not (Test-PathIsDriveRoot $Folder)) { return $false }
    foreach ($marker in @('My Drive', 'My Drive.lnk', 'Other computers', 'Shared drives', '.shortcut-targets-by-id')) {
        if (Test-Path -LiteralPath (Join-Path $Folder $marker)) { return $true }
    }
    return $false
}

# The real My Drive folder below a virtual Drive root: a "My Drive" folder (streaming mode) or the target of
# "My Drive.lnk" (mirror mode, e.g. C:\Users\<name>\Google Drive). Returns '' when it cannot be found.
function Get-GoogleDriveMyDrivePath([string]$Root) {
    $direct = Join-Path $Root 'My Drive'
    if (Test-Path -LiteralPath $direct -PathType Container) { return (Get-Item -LiteralPath $direct).FullName }
    $link = Join-Path $Root 'My Drive.lnk'
    if (Test-Path -LiteralPath $link -PathType Leaf) {
        try {
            $target = (New-Object -ComObject WScript.Shell).CreateShortcut($link).TargetPath
            if ($target -and (Test-Path -LiteralPath $target -PathType Container)) { return $target }
        } catch { }
    }
    return ''
}

function Get-GoogleDriveRootMessage([string]$Folder) {
    $message = "'$Folder' is the Google Drive root, which does not accept files. Choose a folder inside My Drive"
    $myDrive = Get-GoogleDriveMyDrivePath $Folder
    if ($myDrive) { $message += " (for example '$myDrive')" }
    return "$message."
}

# Returns 'Use' or 'Choose'. Enter (or anything but n/no) keeps the saved folder; if no answer can be
# read at all (no console, redirected input) the saved folder is kept too.
function Read-GoogleDriveFolderAction([string]$Previous) {
    try { $answer = Read-Host "Use previous Google Drive folder '$Previous'? [Enter = yes, n = no]" }
    catch { return 'Use' }
    if ("$answer".Trim() -match '^(n|no)$') { return 'Choose' }
    return 'Use'
}

function Select-GoogleDriveFolder([string]$Folder) {
    if (-not $Folder) { $Folder = $env:GYMLOG_DRIVE_FOLDER }
    $settingsPath = Get-GoogleDriveSettingsPath
    if (-not $Folder) {
        $previous = ''
        if (Test-Path -LiteralPath $settingsPath -PathType Leaf) {
            try { $previous = [IO.File]::ReadAllText($settingsPath).Trim() }
            catch { Write-Warning 'The saved Drive folder could not be read. Choose a folder again.' }
        }
        # A saved virtual Drive root (saved before this check existed) is never reused; its My Drive folder,
        # when found, is offered instead (prompt, then dialog preselection).
        if (Test-GoogleDriveVirtualRoot $previous) {
            Write-Warning (Get-GoogleDriveRootMessage $previous)
            $previous = Get-GoogleDriveMyDrivePath $previous
        }
        # The Windows folder dialog often ignores SelectedPath for virtual drives such as Google Drive's G:,
        # so it looked as if the choice was forgotten. Reuse a still-existing saved folder without the dialog.
        if ($previous -and (Test-Path -LiteralPath $previous -PathType Container) -and
            (Read-GoogleDriveFolderAction $previous) -eq 'Use') {
            $Folder = $previous
        }
    }
    if (-not $Folder) {
        $dialog = New-GoogleDriveFolderDialog
        $dialog.Description = 'Choose a Google Drive synced folder (the previous folder is preselected)'
        $dialog.ShowNewFolderButton = $false
        if ($previous -and (Test-Path -LiteralPath $previous -PathType Container)) {
            $dialog.SelectedPath = $previous
        }
        try {
            if ($dialog.ShowDialog().ToString() -ne 'OK') {
                throw 'Google Drive folder selection cancelled. No APK was sent.'
            }
            $Folder = $dialog.SelectedPath
        } finally { $dialog.Dispose() }
    }
    if (-not (Test-Path -LiteralPath $Folder -PathType Container)) {
        throw 'Google Drive folder does not exist. Choose a folder synchronized by Google Drive for desktop.'
    }
    if (Test-GoogleDriveVirtualRoot $Folder) { throw (Get-GoogleDriveRootMessage $Folder) }
    $Folder = (Get-Item -LiteralPath $Folder).FullName
    try {
        [IO.Directory]::CreateDirectory((Split-Path -Parent $settingsPath)) | Out-Null
        [IO.File]::WriteAllText($settingsPath, $Folder, [Text.UTF8Encoding]::new($false))
    } catch { Write-Warning 'The selected folder could not be remembered; this transfer can still continue.' }
    return $Folder
}

# Copy to the user's chosen sync folder; the Drive client owns upload and authentication.
function Send-ApkViaGoogleDrive([string]$Apk, [string]$Folder) {
    if (-not (Test-Path -LiteralPath $Apk -PathType Leaf)) { throw 'APK not found.' }
    if (-not (Test-Path -LiteralPath $Folder -PathType Container)) { throw 'Google Drive folder is no longer available.' }
    if (Test-GoogleDriveVirtualRoot $Folder) { throw (Get-GoogleDriveRootMessage $Folder) }
    $Apk = (Get-Item -LiteralPath $Apk).FullName
    $Folder = (Get-Item -LiteralPath $Folder).FullName
    $number = 1L
    Get-ChildItem -LiteralPath $Folder -File -Filter 'GymLog-*.apk' | ForEach-Object {
        $existing = 0L
        if ($_.Name -match '^GymLog-(\d+)\.apk$' -and [long]::TryParse($Matches[1], [ref]$existing)) {
            $number = [Math]::Max($number, $existing + 1L)
        }
    }
    while ($true) {
        $destination = Join-Path $Folder "GymLog-$number.apk"
        try {
            # Create without overwrite, including when another installer uses the same folder.
            [IO.File]::Copy($Apk, $destination, $false)
            break
        } catch [IO.IOException] {
            $code = $_.Exception.GetBaseException().HResult -band 0xFFFF
            if ($code -notin @(80, 183) -or -not (Test-Path -LiteralPath $destination -PathType Leaf)) {
                throw "Could not create '$destination': $($_.Exception.GetBaseException().Message) Choose a writable folder inside My Drive."
            }
            $number++
        }
    }
    Write-Host "[COPIED] $destination" -ForegroundColor Cyan
    Write-Host '[ACTION REQUIRED] Wait for Google Drive sync. On the phone, open Drive, download this APK and confirm installation. Cloud upload and installation are not verified here.' -ForegroundColor Yellow
}

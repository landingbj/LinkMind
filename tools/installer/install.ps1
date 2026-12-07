function Install-LinkMind {
    $ErrorActionPreference = "Stop"

    # Check for JDK/JRE 8 runtime availability
    # Use cmd.exe for version probing to avoid PowerShell command-resolution differences.
    $javaVersionLine = $null
    try {
        $javaVersionRaw = & cmd.exe /d /c "java -version 2>&1"
        if ($LASTEXITCODE -eq 0 -and $javaVersionRaw) {
            $javaVersionLine = ($javaVersionRaw | Select-Object -First 1 | ForEach-Object { $_.ToString().Trim() })
        }
    } catch {}

    if (-not $javaVersionLine) {
        Write-Host "Error: JDK 8 is required but java runtime was not found."
        Write-Host "Please install JDK 8 and make sure 'java -version' works in this terminal."
        return
    }

    if ($javaVersionLine -notmatch '"1\.8(\.|_)?') {
        Write-Host "Error: JDK 8 is required, but current java version is: $javaVersionLine"
        Write-Host "Please switch JAVA_HOME/PATH to JDK 8 and retry."
        return
    }

    $linkMindDir = Join-Path $HOME "LinkMind"
    $jarName = "LinkMind.jar"
    $downloadsHost = "cdn.linkmind.top"
    $downloadUrl = "https://$downloadsHost/installer/LinkMind.jar"
    $popularSkillsUrl = "https://$downloadsHost/installer/popular_skills.zip"
    $medusaModelUrl = "https://$downloadsHost/installer/medusa.model"
    # $downloadUrl = "http://localhost:8000/LinkMind.jar"
    # $popularSkillsUrl = "http://localhost:8000/popular_skills.zip"
    # $medusaModelUrl = "http://localhost:8000/medusa.model"
    $jarPath = Join-Path $linkMindDir $jarName

    # 1. Ensure LinkMind directory exists
    if (-not (Test-Path $linkMindDir)) {
        New-Item -ItemType Directory -Path $linkMindDir | Out-Null
        Write-Host "Created directory: $linkMindDir"
    } else {
        Write-Host "Directory already exists: $linkMindDir"
    }

    # 2-3. Download jar to a temp file with progress and retry, then move to target
    [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12

    $tempFile = Join-Path ([System.IO.Path]::GetTempPath()) "LinkMind_$([System.Guid]::NewGuid().ToString('N')).jar"
    $maxRetries = 3

    for ($attempt = 1; $attempt -le $maxRetries; $attempt++) {
        try {
            if ($attempt -eq 1) {
                Write-Host "Downloading $downloadUrl ..."
            } else {
                Write-Host "Retry $attempt/$maxRetries ..."
            }

            $webRequest = [System.Net.HttpWebRequest]::Create($downloadUrl)
            $webRequest.Timeout = 60000
            $webRequest.ReadWriteTimeout = 600000
            $webRequest.KeepAlive = $true

            $totalRead = 0
            if ((Test-Path $tempFile) -and $attempt -gt 1) {
                $totalRead = (Get-Item $tempFile).Length
                $webRequest.AddRange([int]$totalRead)
                Write-Host "  Resuming from $([math]::Round($totalRead / 1MB, 2)) MB ..."
            }

            $response = $webRequest.GetResponse()
            if ($totalRead -gt 0 -and $response.StatusCode -ne [System.Net.HttpStatusCode]::PartialContent) {
                Write-Host "  Server did not resume the download; restarting from 0 MB ..."
                $response.Close()
                Remove-Item $tempFile -Force -ErrorAction SilentlyContinue

                $totalRead = 0
                $webRequest = [System.Net.HttpWebRequest]::Create($downloadUrl)
                $webRequest.Timeout = 60000
                $webRequest.ReadWriteTimeout = 600000
                $webRequest.KeepAlive = $true
                $response = $webRequest.GetResponse()
            }

            $totalBytes = $response.ContentLength + $totalRead
            $responseStream = $response.GetResponseStream()

            if ($totalRead -gt 0) {
                $fileStream = [System.IO.File]::Open($tempFile, [System.IO.FileMode]::Append)
            } else {
                $fileStream = [System.IO.File]::Create($tempFile)
            }

            $buffer = New-Object byte[] 65536
            $bytesRead = 0
            $lastPercent = -1
            $sw = [System.Diagnostics.Stopwatch]::StartNew()

            while (($bytesRead = $responseStream.Read($buffer, 0, $buffer.Length)) -gt 0) {
                $fileStream.Write($buffer, 0, $bytesRead)
                $totalRead += $bytesRead

                if ($totalBytes -gt 0) {
                    $percent = [math]::Floor($totalRead * 100 / $totalBytes)
                    if ($percent -ne $lastPercent) {
                        $lastPercent = $percent
                        $elapsedSec = $sw.Elapsed.TotalSeconds
                        $speed = if ($elapsedSec -gt 0) { $totalRead / $elapsedSec } else { 0 }
                        $speedMB = [math]::Round($speed / 1MB, 2)
                        $downloadedMB = [math]::Round($totalRead / 1MB, 2)
                        $totalMB = [math]::Round($totalBytes / 1MB, 2)
                        Write-Host -NoNewline ("`r  Progress: $percent%  ($downloadedMB / $totalMB MB)  Speed: $speedMB MB/s   ")
                    }
                } else {
                    $downloadedMB = [math]::Round($totalRead / 1MB, 2)
                    Write-Host -NoNewline ("`r  Downloaded: $downloadedMB MB   ")
                }
            }

            Write-Host ""
            $fileStream.Close()
            $responseStream.Close()
            $response.Close()

            $downloadedBytes = (Get-Item $tempFile).Length
            if ($totalBytes -gt 0 -and $downloadedBytes -ne $totalBytes) {
                throw "Incomplete download: expected $totalBytes bytes but got $downloadedBytes bytes."
            }

            try {
                Add-Type -AssemblyName System.IO.Compression.FileSystem -ErrorAction SilentlyContinue
                $jar = [System.IO.Compression.ZipFile]::OpenRead($tempFile)
                $jar.Dispose()
            } catch {
                Remove-Item $tempFile -Force -ErrorAction SilentlyContinue
                throw "Downloaded file is not a valid jar archive: $($_.Exception.Message)"
            }

            break
        } catch {
            Write-Host ""
            Write-Host "Warning: Download interrupted - $($_.Exception.Message)"
            if ($fileStream) { try { $fileStream.Close() } catch {} }
            if ($responseStream) { try { $responseStream.Close() } catch {} }
            if ($response) { try { $response.Close() } catch {} }

            if ($attempt -ge $maxRetries) {
                Write-Host "Error: Failed to download after $maxRetries attempts."
                if (Test-Path $tempFile) {
                    Remove-Item $tempFile -Force -ErrorAction SilentlyContinue
                }
                return
            }
            $waitSec = $attempt * 3
            Write-Host "  Waiting $waitSec seconds before retrying..."
            Start-Sleep -Seconds $waitSec
        }
    }

    Copy-Item -Path $tempFile -Destination $jarPath -Force
    if (Test-Path $tempFile) {
        Remove-Item $tempFile -Force -ErrorAction SilentlyContinue
    }
    Write-Host "Download complete: $jarPath"

    # 4-5. Ask user questions and run InstallerUtil
    function Read-YesNo($prompt, $defaultAnswer = "no") {
        $normalizedDefault = if ($defaultAnswer -and $defaultAnswer.Trim().ToLower() -eq "yes") { "yes" } else { "no" }
        $answer = Read-Host "$prompt (yes/no) [$normalizedDefault]"
        $answer = $answer.Trim().ToLower()
        if ([string]::IsNullOrEmpty($answer)) {
            return ($normalizedDefault -eq "yes")
        }
        return ($answer -eq "yes" -or $answer -eq "y")
    }

    function Update-JarEntryFromFile($jarFilePath, $entryName, $sourceFilePath) {
        if (-not (Test-Path $jarFilePath -PathType Leaf)) {
            Write-Host "Error: Jar file does not exist: $jarFilePath"
            return $false
        }
        if (-not (Test-Path $sourceFilePath -PathType Leaf)) {
            Write-Host "Error: Source file does not exist: $sourceFilePath"
            return $false
        }

        Add-Type -AssemblyName System.IO.Compression
        Add-Type -AssemblyName System.IO.Compression.FileSystem

        $stagedJar = Join-Path ([System.IO.Path]::GetTempPath()) "LinkMindUpdated_$([System.Guid]::NewGuid().ToString('N')).jar"
        try {
            Copy-Item -Path $jarFilePath -Destination $stagedJar -Force
            $zip = [System.IO.Compression.ZipFile]::Open($stagedJar, [System.IO.Compression.ZipArchiveMode]::Update)
            try {
                $existingEntry = $zip.GetEntry($entryName)
                if ($existingEntry) {
                    $existingEntry.Delete()
                }
                [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile(
                    $zip,
                    $sourceFilePath,
                    $entryName,
                    [System.IO.Compression.CompressionLevel]::Optimal
                ) | Out-Null
            } finally {
                if ($zip) {
                    $zip.Dispose()
                }
            }

            $expectedLength = (Get-Item $sourceFilePath).Length
            $zipRead = [System.IO.Compression.ZipFile]::OpenRead($stagedJar)
            try {
                $updatedEntry = $zipRead.GetEntry($entryName)
                if (-not $updatedEntry) {
                    throw "Updated jar does not contain $entryName"
                }
                if ($updatedEntry.Length -ne $expectedLength) {
                    throw "Updated $entryName size mismatch: expected $expectedLength bytes but got $($updatedEntry.Length) bytes"
                }
            } finally {
                if ($zipRead) {
                    $zipRead.Dispose()
                }
            }

            [System.IO.File]::Copy($stagedJar, $jarFilePath, $true)
            return $true
        } catch {
            Write-Host "Error: Failed to update $jarFilePath with $entryName - $($_.Exception.Message)"
            return $false
        } finally {
            if (Test-Path $stagedJar) {
                Remove-Item -Path $stagedJar -Force -ErrorAction SilentlyContinue
            }
        }
    }

    function Start-LinkMindAndWait {
        param([string]$InstallDir, [string]$JarFilePath)

        $logsDir = Join-Path $InstallDir "logs"
        New-Item -ItemType Directory -Path $logsDir -Force | Out-Null
        $timestamp = Get-Date -Format "yyyyMMdd-HHmmss"
        $stdoutLog = Join-Path $logsDir "linkmind-$timestamp.out.log"
        $stderrLog = Join-Path $logsDir "linkmind-$timestamp.err.log"

        Write-Host "Starting LinkMind and waiting for http://localhost:8080 ..."
        $process = Start-Process -FilePath "java" -WorkingDirectory $InstallDir -PassThru `
            -ArgumentList @("-jar", ('"{0}"' -f $JarFilePath), "--enable-sync=false") `
            -RedirectStandardOutput $stdoutLog -RedirectStandardError $stderrLog

        for ($attempt = 1; $attempt -le 30; $attempt++) {
            if ($process.HasExited) {
                break
            }
            try {
                $response = Invoke-WebRequest -Uri "http://localhost:8080/" -UseBasicParsing -TimeoutSec 3
                if ($response.StatusCode -ge 200 -and $response.StatusCode -lt 500) {
                    Write-Host "LinkMind started successfully: http://localhost:8080/"
                    Write-Host "Startup logs: $stdoutLog"
                    return $true
                }
            } catch {}
            Start-Sleep -Seconds 2
        }

        if (-not $process.HasExited) {
            Stop-Process -Id $process.Id -Force -ErrorAction SilentlyContinue
        }
        Write-Host "Error: LinkMind did not become available at http://localhost:8080/."
        Write-Host "Startup logs: $stdoutLog"
        if (Test-Path $stderrLog) {
            Get-Content -Path $stderrLog -Tail 40 -ErrorAction SilentlyContinue
        }
        return $false
    }

    $skillsRoot = ""
    $installMedusa = $false
    $installSkills = $false
    $injectAgent = 0
    $deerFlowPath = ""
    $openHumanPath = ""

    function Read-InjectAgentChoice {
        while ($true) {
            Write-Host "Inject Agent Framework:"
            Write-Host "  1) openclaw"
            Write-Host "  2) deer-flow"
            Write-Host "  3) hermes"
            Write-Host "  4) openhuman"
            $answer = (Read-Host "Please choose [1]").Trim().ToLower()
            if ([string]::IsNullOrEmpty($answer) -or $answer -eq "1" -or $answer -eq "openclaw") {
                return 1
            }
            if ($answer -eq "2" -or $answer -eq "deer-flow" -or $answer -eq "deerflow") {
                return (1 -shl 1)
            }
            if ($answer -eq "3" -or $answer -eq "hermes") {
                return (1 -shl 2)
            }
            if ($answer -eq "4" -or $answer -eq "openhuman") {
                return (1 -shl 3)
            }
            Write-Host "Invalid choice. Please enter 1, 2, 3 or 4."
        }
    }

    function Read-DeerFlowPath {
        while ($true) {
            $answer = (Read-Host "Please enter deer-flow install directory").Trim()
            if ([string]::IsNullOrEmpty($answer)) {
                Write-Host "deer-flow install directory is required."
                continue
            }
            if (-not (Test-Path $answer -PathType Container)) {
                Write-Host "Directory does not exist: $answer"
                continue
            }
            return $answer
        }
    }

    function Read-OpenHumanPath {
        while ($true) {
            $answer = (Read-Host "Please enter OpenHuman config directory or config.toml path [auto-detect]").Trim()
            if ([string]::IsNullOrEmpty($answer)) {
                return ""
            }
            if ((Test-Path $answer -PathType Container) -or (Test-Path $answer -PathType Leaf)) {
                return $answer
            }
            Write-Host "Path does not exist: $answer"
        }
    }

    if (Read-YesNo "Would you like to connect LinkMind to an installed Agent framework?" "no") {
        $injectAgent = Read-InjectAgentChoice
        if ($injectAgent -eq (1 -shl 1)) {
            $deerFlowPath = Read-DeerFlowPath
        }
        if ($injectAgent -eq (1 -shl 3)) {
            $openHumanPath = Read-OpenHumanPath
            if ([string]::IsNullOrWhiteSpace($env:LINKMIND_API_KEY)) {
                Write-Host "Tip: set LINKMIND_API_KEY before running this installer so OpenHuman can authenticate to LinkMind."
            }
        }
    }

    $installSkills = Read-YesNo "Would you like to install popular skills? This downloads the popular skills package" "yes"
    $installMedusa = Read-YesNo "Would you like to install Medusa Accelerator? This downloads a large model file (100+ MB)"

    if ($installSkills) {
            $popularSkillsZip = Join-Path $linkMindDir "popular_skills.zip"
            $skillsRoot = Join-Path (Join-Path $linkMindDir "skills") "popular_skills"
            $skillsExtractDir = Join-Path ([System.IO.Path]::GetTempPath()) "LinkMindSkills_$([System.Guid]::NewGuid().ToString('N'))"
            New-Item -ItemType Directory -Path $skillsExtractDir | Out-Null
            try {
                Write-Host "Downloading $popularSkillsUrl ..."
                Invoke-WebRequest -Uri $popularSkillsUrl -OutFile $popularSkillsZip -UseBasicParsing
                Expand-Archive -Path $popularSkillsZip -DestinationPath $skillsExtractDir -Force

                $expectedSkillsRoot = Join-Path (Join-Path $linkMindDir "skills") "popular_skills"
                $resolvedSkillsRoot = [System.IO.Path]::GetFullPath($skillsRoot)
                $resolvedExpectedSkillsRoot = [System.IO.Path]::GetFullPath($expectedSkillsRoot)
                if ($resolvedSkillsRoot -ne $resolvedExpectedSkillsRoot) {
                    Write-Host "Error: Refusing to replace unexpected skills directory: $skillsRoot"
                    return
                }
                if (Test-Path $skillsRoot) {
                    Remove-Item -Path $skillsRoot -Recurse -Force
                }
                New-Item -ItemType Directory -Path $skillsRoot | Out-Null

                $skillsSourceRoot = $skillsExtractDir
                $nestedPopularSkills = Join-Path $skillsExtractDir "popular_skills"
                if (Test-Path $nestedPopularSkills -PathType Container) {
                    $skillsSourceRoot = $nestedPopularSkills
                }
                Copy-Item -Path (Join-Path $skillsSourceRoot "*") -Destination $skillsRoot -Recurse -Force
                Write-Host "Popular skills installed into: $skillsRoot"
            } finally {
                if (Test-Path $skillsExtractDir) {
                    Remove-Item -Path $skillsExtractDir -Recurse -Force -ErrorAction SilentlyContinue
                }
            }
    } else {
        Write-Host "Skipping popular skills installation."
    }

    if ($installMedusa) {
        $medusaModelPath = Join-Path $linkMindDir "medusa.model"
        Write-Host "Downloading $medusaModelUrl ..."
        Invoke-WebRequest -Uri $medusaModelUrl -OutFile $medusaModelPath -UseBasicParsing

        if (-not (Update-JarEntryFromFile $jarPath "medusa.model" $medusaModelPath)) {
            return
        }
        Write-Host "Medusa Accelerator model installed into: $jarPath"
    }

    # $exportToOpenClaw = Read-YesNo "Would you like to inject LinkMind into OpenClaw?"
    # $importFromOpenClaw = Read-YesNo "Would you like to import OpenClaw configurations into LinkMind?"
    #
    # $exportVal = if ($exportToOpenClaw) { "true" } else { "false" }
    # $importVal = if ($importFromOpenClaw) { "true" } else { "false" }

    Write-Host "Running installer..."
    # "--export-to-openclaw=$exportVal"
    # "--import-from-openclaw=$importVal"
    java -cp $jarPath ai.starter.InstallerUtil "--skills-root=$skillsRoot" "--install-medusa=$installMedusa" "--inject-agent=$injectAgent" "--deer-flow-path=$deerFlowPath" "--openhuman-path=$openHumanPath"
    if ($LASTEXITCODE -ne 0) {
        Write-Host "Error: Installer exited with code $LASTEXITCODE"
        return
    }

    # The setup phase completed. Do not claim the application is usable until its HTTP endpoint responds.
    Write-Host ""
    Write-Host "LinkMind installation setup completed."
    Write-Host ""

    # 7. Optionally start LinkMind
    $startNow = Read-YesNo "Would you like to start LinkMind now?"
    if ($startNow) {
        if (-not (Start-LinkMindAndWait -InstallDir $linkMindDir -JarFilePath $jarPath)) {
            return
        }
    } else {
        Write-Host "You can start LinkMind later by running:"
        Write-Host "  cd $linkMindDir && java -jar $jarName --enable-sync=false"
    }
}

Install-LinkMind

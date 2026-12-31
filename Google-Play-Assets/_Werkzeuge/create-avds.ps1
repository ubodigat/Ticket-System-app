# Legt Emulatoren mit exakt den Play-Store-Zielaufloesungen an. Nutzt nur das bereits installierte
# System-Image (kein Download) und veraendert keine bestehenden AVDs. Erneutes Ausfuehren ueberschreibt
# nur die eigenen PlayShot_*-Konfigurationen.
$ErrorActionPreference = 'Stop'
$avdRoot = Join-Path $env:USERPROFILE '.android\avd'
$image   = 'system-images\android-37.2\google_apis_playstore\x86_64\'
$target  = 'android-37.2'

$devices = @(
  @{ Name = 'PlayShot_Phone';    Display = 'PlayShot Phone 1080x1920';     W = 1080; H = 1920; Dpi = 420; Orient = 'portrait';  Ram = 3072 },
  @{ Name = 'PlayShot_Tablet7';  Display = 'PlayShot Tablet 7in 1920x1080'; W = 1920; H = 1080; Dpi = 280; Orient = 'landscape'; Ram = 4096 },
  @{ Name = 'PlayShot_Tablet10'; Display = 'PlayShot Tablet 10in 2560x1440'; W = 2560; H = 1440; Dpi = 320; Orient = 'landscape'; Ram = 4096 }
)

foreach ($d in $devices) {
  $dir = Join-Path $avdRoot "$($d.Name).avd"
  New-Item -ItemType Directory -Force -Path $dir | Out-Null
  @"
avd.ini.encoding=UTF-8
path=$dir
path.rel=avd\$($d.Name).avd
target=$target
"@ | Set-Content -Encoding ASCII (Join-Path $avdRoot "$($d.Name).ini")

  @"
AvdId=$($d.Name)
PlayStore.enabled=true
abi.type=x86_64
avd.ini.displayname=$($d.Display)
avd.ini.encoding=UTF-8
disk.dataPartition.size=6G
fastboot.forceColdBoot=no
fastboot.forceFastBoot=yes
hw.accelerometer=yes
hw.audioInput=no
hw.battery=yes
hw.camera.back=virtualscene
hw.camera.front=emulated
hw.cpu.arch=x86_64
hw.cpu.ncore=4
hw.dPad=no
hw.gps=yes
hw.gpu.enabled=yes
hw.gpu.mode=auto
hw.initialOrientation=$($d.Orient)
hw.keyboard=yes
hw.lcd.density=$($d.Dpi)
hw.lcd.width=$($d.W)
hw.lcd.height=$($d.H)
hw.mainKeys=no
hw.ramSize=$($d.Ram)
hw.sdCard=no
hw.trackBall=no
image.sysdir.1=$image
runtime.network.latency=none
runtime.network.speed=full
showDeviceFrame=no
skin.dynamic=yes
skin.name=$($d.W)x$($d.H)
tag.display=Google Play
tag.displaynames=Google Play
tag.id=google_apis_playstore
tag.ids=google_apis_playstore
target=$target
vm.heapSize=512
"@ | Set-Content -Encoding ASCII (Join-Path $dir 'config.ini')
  "angelegt: $($d.Name) ($($d.W)x$($d.H) @ $($d.Dpi)dpi, $($d.Orient))"
}

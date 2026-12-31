# Einmalige Migration (Phase 3): Oberflaeche von :app nach :shared/commonMain verschieben (git mv, Historie bleibt).
# Paketnamen bleiben gleich; plattformspezifische Teile werden danach in androidMain/iosMain ausgelagert.
$ErrorActionPreference = 'Stop'
$env:GIT_ASK_YESNO = 'false'
Set-Location (Resolve-Path (Join-Path $PSScriptRoot '..\..'))

$from = 'app/src/main/java/com/ubodigat/ticketsystem'
$to = 'shared/src/commonMain/kotlin/com/ubodigat/ticketsystem'
$moves = @(
    'core/designsystem/Components.kt', 'core/designsystem/Formatting.kt', 'core/designsystem/Forms.kt',
    'core/designsystem/Theme.kt', 'core/designsystem/UserAvatar.kt', 'core/branding/CompanyLogo.kt',
    'feature/auth/LoginScreen.kt', 'feature/devices/DeviceScreens.kt', 'feature/home/HomeScreen.kt',
    'feature/onboarding/AddServerScreen.kt', 'feature/profile/KnowledgeScreen.kt', 'feature/profile/ProfileScreen.kt',
    'feature/scanner/ScannerScreen.kt', 'feature/tickets/CreateTicketScreen.kt', 'feature/tickets/TicketDetailScreen.kt',
    'feature/tickets/TicketListScreen.kt', 'feature/work/DocumentActivityDialog.kt', 'feature/work/TodoDetailScreen.kt',
    'feature/work/WorkScreens.kt', 'navigation/AppShell.kt', 'navigation/AppTopBar.kt', 'navigation/Routes.kt',
    'navigation/ServerConnectivityViewModel.kt'
)
foreach ($m in $moves) {
    $dest = "$to/$m"
    New-Item -ItemType Directory -Force -Path (Split-Path $dest) | Out-Null
    git mv "$from/$m" $dest
}
git mv "$from/AppModule.kt" "$to/di/UiModule.kt"

New-Item -ItemType Directory -Force -Path 'shared/src/commonMain/composeResources/drawable' | Out-Null
git mv 'app/src/main/res/drawable-nodpi/ubodigat_logo.png' 'shared/src/commonMain/composeResources/drawable/ubodigat_logo.png'
git add shared/src/commonMain/composeResources shared/src/commonMain/kotlin/com/ubodigat/ticketsystem/shared/icons tools
Write-Output 'UI verschoben.'

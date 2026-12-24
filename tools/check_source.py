#!/usr/bin/env python3
# SPDX-License-Identifier: Apache-2.0
"""Validate plugin resources, selected features and least-privilege packaging."""
import json
from pathlib import Path
import re
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
A = "{http://schemas.android.com/apk/res/android}"


def main():
    for file in (ROOT / "app/res").rglob("*.xml"):
        ET.parse(file)
    for file in (ROOT / "app/res/raw").glob("*.json"):
        document = json.loads(file.read_text())
        assert document["layers"] and document["assets"] == [], file
        assert document["op"] > document["ip"] and document["fr"] == 30, file
    manifest = ET.parse(ROOT / "app/AndroidManifest.xml").getroot()
    assert manifest.get("package") == "org.hecker.suite"
    assert A + "sharedUserId" not in manifest.attrib
    permissions = {node.get(A + "name") for node in manifest.findall("uses-permission")}
    assert permissions == {
        "android.permission.CAMERA", "android.permission.SYSTEM_CAMERA",
        "android.permission.HIDE_OVERLAY_WINDOWS", "android.permission.USE_BIOMETRIC",
        "android.permission.QUERY_ALL_PACKAGES", "android.permission.HECKER_SUITE_APP_LOCK",
        "android.permission.ACCESS_FPS_COUNTER", "android.permission.REAL_GET_TASKS",
        "android.permission.MANAGE_ACTIVITY_TASKS", "android.permission.START_ACTIVITIES_FROM_BACKGROUND",
        "android.permission.SYSTEM_ALERT_WINDOW", "android.permission.KILL_BACKGROUND_PROCESSES",
        "android.permission.KILL_ALL_BACKGROUND_PROCESSES", "android.permission.FORCE_STOP_PACKAGES", "android.permission.CONTROL_DISPLAY_BRIGHTNESS",
        "android.permission.MODIFY_AUDIO_SETTINGS", "android.permission.MANAGE_GAME_MODE", "android.permission.ACCESS_NETWORK_STATE",
        "android.permission.INTERNET", "android.permission.ACCESS_LOCAL_NETWORK", "org.hecker.netlab.permission.CONTROL", "org.hecker.vpn.permission.CONTROL", "org.hecker.vault.permission.OPEN",
        "android.permission.ACCESS_NOTIFICATION_POLICY", "android.permission.READ_FRAME_BUFFER",
        "android.permission.POST_NOTIFICATIONS", "android.permission.FOREGROUND_SERVICE",
        "android.permission.FOREGROUND_SERVICE_SPECIAL_USE", "android.permission.FOREGROUND_SERVICE_MEDIA_PROJECTION",
        "android.permission.RECEIVE_BOOT_COMPLETED", "android.permission.MANAGE_ROLE_HOLDERS",
        "android.permission.CHANGE_OVERLAY_PACKAGES", "android.permission.REBOOT",
        "android.permission.WRITE_SECURE_SETTINGS", "android.permission.SET_WALLPAPER",
        "android.permission.READ_WALLPAPER_INTERNAL"}
    assert not any("TEST_LOCK_APPS" in p for p in permissions)
    # LAN discovery needs sockets; hotspot administration remains in a separate UID.
    assert not {"android.permission.NETWORK_SETTINGS", "android.permission.TETHER_PRIVILEGED",
                "android.permission.NETWORK_STACK"} & permissions
    app = manifest.find("application")
    assert app.get(A + "allowBackup") == "false"
    exported = [node.get(A + "name") for node in app.findall("activity")
                if node.get(A + "exported") == "true"]
    assert exported == [".SuiteRouterActivity"]
    permission = manifest.find("permission")
    assert permission.get(A + "name") == "org.hecker.suite.permission.OPEN_FEATURE"
    assert permission.get(A + "protectionLevel") == "signature"
    assert app.find("activity").get(A + "permission") == permission.get(A + "name")
    assert not manifest.findall(".//action[@" + A + "name='com.android.settings.action.IA_SETTINGS']")
    native = ET.parse(ROOT / "settings/suite/AndroidManifest.xml").getroot()
    assert native.find("application/activity").get(A + "name") == "org.hecker.suite.SuiteActivity"
    assert native.find("uses-permission").get(A + "name") == permission.get(A + "name")
    aliases=app.findall("activity-alias")
    assert len(aliases)==1 and aliases[0].get(A+"name")==".GameSpaceLauncher"
    assert aliases[0].get(A+"targetActivity")==".GamingActivity" and aliases[0].get(A+"exported")=="true"
    assert aliases[0].find("intent-filter/category").get(A+"name")=="android.intent.category.LAUNCHER"
    assert len(manifest.findall(".//category[@"+A+"name='android.intent.category.LAUNCHER']"))==1
    library=app.find("provider[@"+A+"name='.GamingLibraryProvider']")
    assert library.get(A+"readPermission")=="org.hecker.suite.permission.READ_GAME_LIBRARY"
    assert library.get(A+"writePermission")==library.get(A+"readPermission")
    assert manifest.find("permission[@"+A+"name='org.hecker.suite.permission.READ_GAME_LIBRARY']").get(A+"protectionLevel")=="signature"
    services = {node.get(A + "name"): node for node in app.findall("service")}
    tiles = {".SuiteTileService", ".MotionSenseTileService", ".FaceUnlockTileService", ".NetworkLabTileService", ".SensorRecoveryTileService", ".HeckerVpnTileService"}
    assert set(services) == {".GamingService", ".GamingRecordingService", ".GamingDanmakuService", ".DepthWallpaperJob"} | tiles
    for name, node in services.items():
        assert node.get(A + "exported") == ("true" if name in tiles or name == ".DepthWallpaperJob" else "false")
        if name == ".DepthWallpaperJob":
            assert node.get(A + "permission") == "android.permission.BIND_JOB_SERVICE"
        if name == ".GamingDanmakuService":
            assert node.get(A + "permission") == "android.permission.BIND_NOTIFICATION_LISTENER_SERVICE"
            assert node.find("intent-filter/action").get(A + "name") == "android.service.notification.NotificationListenerService"
        if name in tiles:
            assert node.get(A + "permission") == "android.permission.BIND_QUICK_SETTINGS_TILE"
            assert node.find("intent-filter/action").get(A + "name") == "android.service.quicksettings.action.QS_TILE"
    assert services[".GamingService"].get(A + "foregroundServiceType") == "specialUse"
    assert services[".GamingRecordingService"].get(A + "foregroundServiceType") == "mediaProjection"
    receivers = app.findall("receiver")
    assert {node.get(A + "name") for node in receivers} == {".GamingBootReceiver", ".AppearanceBootReceiver"}
    assert all(node.get(A + "exported") == "false" for node in receivers)
    appearance = next(node for node in receivers if node.get(A + "name") == ".AppearanceBootReceiver")
    assert appearance.get(A + "directBootAware") == "true"
    assert {node.get(A + "name") for node in appearance.findall("intent-filter/action")} == {
        "android.intent.action.LOCKED_BOOT_COMPLETED", "android.intent.action.BOOT_COMPLETED",
        "android.intent.action.MY_PACKAGE_REPLACED", "android.intent.action.WALLPAPER_CHANGED"}
    allowlist = ET.parse(ROOT / "configs/privapp-permissions-hecker-suite.xml").getroot()
    assert {node.get("name") for node in allowlist.findall(".//permission")} == {
        "android.permission.SYSTEM_CAMERA", "android.permission.ACCESS_FPS_COUNTER", "android.permission.MANAGE_GAME_MODE",
        "android.permission.REAL_GET_TASKS", "android.permission.START_ACTIVITIES_FROM_BACKGROUND",
        "android.permission.KILL_ALL_BACKGROUND_PROCESSES", "android.permission.FORCE_STOP_PACKAGES",
        "android.permission.CHANGE_OVERLAY_PACKAGES", "android.permission.REBOOT",
        "android.permission.WRITE_SECURE_SETTINGS", "android.permission.READ_WALLPAPER_INTERNAL"}
    freeform = ET.parse(ROOT / "configs/hecker-suite-freeform.xml").getroot()
    assert [node.get("name") for node in freeform.findall("feature")] == ["android.software.freeform_window_management"]
    assert '"HeckerSuiteFreeformFeature"' in (ROOT / "Android.bp").read_text()
    assert 'tests/' not in re.search(r'(?ms)^android_app\s*\{.*?^\}', (ROOT / "Android.bp").read_text()).group()
    release = (ROOT / "release/release_configs/hecker_suite.textproto").read_text()
    assert 'inherits: "cp2a"' in release and 'name: "hecker_suite"' in release
    for name in ("app_lock_apis", "app_lock_core"):
        flag = (ROOT / "flags/security" / (name + "_flag_values.textproto")).read_text()
        assert 'name: "' + name + '"' in flag and "state: ENABLED" in flag
        assert "permission: READ_ONLY" in flag
    print("Suite resources, Lottie, gaming service/capture boundaries, freeform feature and permissions: PASS")
    from check_netlab import check as check_netlab
    check_netlab(ROOT)


if __name__ == "__main__": main()

#!/usr/bin/env python3
"""XVpn 디자인 적용: 오버레이를 복사하고, 필요 없는 화면/의존성을 제거하고, 앱 이름·ID·버전을 바꾼다.

저장소 루트에서 실행한다. 한글화(localize_ko.py) 보다 먼저 실행해야 한다.
"""
import re
import sys
import zipfile
from pathlib import Path

ROOT = Path(".").resolve()
OVERLAY = ROOT / "xvpn-overlay.zip"
APP = ROOT / "app"
JAVA = APP / "src/main/java/com/xiaohe/vpn"


def fail(msg):
    print(f"::error::{msg}")
    sys.exit(1)


def edit(path, fn, must_change=True):
    if not path.exists():
        fail(f"파일 없음: {path}")
    old = path.read_text(encoding="utf-8")
    new = fn(old)
    if must_change and new == old:
        fail(f"패치가 적용되지 않았습니다: {path}")
    path.write_text(new, encoding="utf-8")
    print(f"patched  {path.relative_to(ROOT)}")


def main():
    if not OVERLAY.exists():
        fail("xvpn-overlay.zip 이 저장소 루트에 없습니다.")
    if not APP.exists():
        fail("app/ 디렉터리가 없습니다. 저장소 루트에서 실행하세요.")

    # 1) 오버레이 복사 (새 홈/설정/테마, 아이콘, 문자열)
    with zipfile.ZipFile(OVERLAY) as z:
        z.extractall(ROOT)
        print(f"overlay  {len(z.namelist())}개 파일 복사")

    # 2) 업데이트 / 메뉴 / 모드 / 구독 관리 등 하위 화면 삭제
    for name in ("ui/ModeScreens.kt", "ui/MenuScreens.kt"):
        p = JAVA / name
        if p.exists():
            p.unlink()
            print(f"removed  {p.relative_to(ROOT)}")

    # 3) 기본 테마를 다크로
    edit(JAVA / "AppSettings.kt",
         lambda s: s.replace('val theme: String = "light"', 'val theme: String = "dark"'))

    # 4) Gradle: 앱 ID / 버전 / APK 이름 / QR 스캔 의존성 제거
    def gradle(s):
        s = s.replace('applicationId = "com.xiaohe.vpn"', 'applicationId = "com.xvpn.app"')
        s = re.sub(r"versionCode = \d+", "versionCode = 200", s)
        s = re.sub(r'versionName = "[^"]*"', 'versionName = "1.0.0"', s)
        s = s.replace('"xehn-$buildVersionName.apk"', '"xvpn-$buildVersionName.apk"')
        s = re.sub(r'\n[ \t]*implementation\("com\.journeyapps:zxing-android-embedded:[^"]*"\)', "", s)
        return s
    edit(APP / "build.gradle.kts", gradle)

    # 5) 매니페스트: 카메라 권한 제거 (QR 가져오기를 없앴으므로)
    def manifest(s):
        s = re.sub(r'\n[ \t]*<uses-permission android:name="android\.permission\.CAMERA" />', "", s)
        s = re.sub(r'\n[ \t]*<uses-feature android:name="android\.hardware\.camera"[^>]*/>', "", s)
        return s
    edit(APP / "src/main/AndroidManifest.xml", manifest)

    # 6) 남은 소스가 삭제된 심볼을 참조하지 않는지 확인
    banned = ["ScanContract", "ModeScreen(", "MenuDrawer", "XiaoheTheme", "UpdateScreen",
              "LanShareScreen", "journeyapps", "Page.Settings", "AppLinks"]
    bad = []
    for p in JAVA.rglob("*.kt"):
        t = p.read_text(encoding="utf-8", errors="ignore")
        for b in banned:
            if b in t:
                bad.append(f"{p.relative_to(ROOT)}: {b}")
    if bad:
        fail("삭제된 코드를 참조하는 곳이 남아 있습니다:\n  " + "\n  ".join(bad))

    # 7) 오버레이 zip 자체는 빌드에 필요 없다
    print("XVpn 디자인 적용 완료")


if __name__ == "__main__":
    main()

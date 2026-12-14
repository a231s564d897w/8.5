# S10e 퀵 설정 그리드

**Samsung Galaxy S10e (SM-G970F, Exynos)** 전용 LSPosed / Vector 모듈입니다. 순정 세로 퀵 설정 그리드의 기본 **4열**을 **4, 5, 6, 7, 8열** 중에서 선택할 수 있도록 확장합니다.

## 대상 기기

이 수정은 ApricityROM One UI 8.5 Beta v2.0 / Android 16을 실행하는 프로젝트의 Galaxy S10e를 대상으로 개발합니다. 해당 SystemUI의 DEX 구조를 직접 확인했습니다. 다른 S10e 펌웨어, One UI 빌드, 기기 및 ROM 포트와의 호환성은 확인되지 않았습니다.

## 변경하는 기능

- 세로 Quick Settings Compose 그리드 렌더러에 선택한 열 수를 전달합니다.
- 편집 포커스 그리드에도 동일한 열 수를 적용합니다.
- Samsung GridStore의 실시간 경계 및 세로 재정렬 경로를 선택한 너비와 현재 행 수에 맞춥니다.
- 타일 크기 조절 제한과 span 검증을 선택한 그리드 너비(최대 8열)까지 확장합니다.
- 기본값은 4열입니다. 설정이 없거나 읽히지 않으면 순정 4열을 유지합니다.

**타일 순서, 추가/삭제, 편집 트랜잭션, 저장 및 잘못된 드롭의 롤백은 Samsung 순정 기능이 계속 담당합니다.** 별도 타일 저장소나 대체 편집기를 만들지 않습니다.

## 설정 앱

모듈 설정 화면은 Material 3 테마를 사용합니다. 지원 기기에서는 동적 색상을 적용하고, 라이트/다크 모드, 4~8열 선택 버튼, 애니메이션 그리드 미리보기, 상태 카드, Material 초기화/재시작 동작을 제공합니다. 이 변경은 **모듈 설정 앱에만** 적용되며 Samsung SystemUI 자체의 디자인은 변경하지 않습니다.

## 의도적으로 제외한 기능

이 프로젝트는 태블릿용 원본 기능을 유지하지 않습니다. 듀얼 셰이드, 알림 카드 레이아웃, 2열 알림, 배경 블러, 태블릿 패널 너비, 가로 그리드 편집, 타일 박스 레이아웃, 태블릿 UI 확대 훅을 설치하지 않습니다. 가로 Quick Settings는 Samsung 순정 동작을 유지합니다.

Xposed 적용 범위는 `com.android.systemui`만 포함합니다.

## 설치

1. [main의 최신 성공 **Android Release APK** 워크플로](https://github.com/a231s564d897w/8.5/actions/workflows/android-release.yml)에서 `app-release.apk`와 SHA-256 체크섬을 다운로드해 설치합니다.
2. LSPosed 또는 Vector에서 **S10e 퀵 설정 그리드**를 활성화하고 **System UI**(`com.android.systemui`) 스코프를 확인합니다.
3. 앱을 열어 4~8열을 선택합니다.
4. **System UI 재시작**을 누르고 확인합니다.

재시작 버튼은 사용자가 명시적으로 확인한 경우에만 루트를 사용합니다. 훅 자체는 루트를 요청하지 않습니다.

## CI 서명 안내

각 CI 실행은 임시 서명 키를 새로 생성해 APK에 서명하고 검증한 뒤 러너에서 삭제합니다. 개인 키는 Git에 저장하거나 아티팩트에 포함하지 않습니다. 실행마다 서명자가 달라지므로 이전 CI APK 위에 새 APK를 업데이트 설치할 수 없습니다. 다른 실행의 APK를 설치하려면 기존 모듈 앱을 먼저 삭제해야 합니다. 앱 설정도 함께 삭제되므로 열 수와 LSPosed / Vector 스코프를 다시 확인해야 합니다.

## 빌드

JDK 17, Android SDK platform 36, Build Tools 36.0.0 및 Gradle 의존성을 받을 네트워크 연결이 필요합니다.

```bash
python3 scripts/check_scope.py
bash scripts/build-release.sh
```

로컬 빌드 스크립트는 시스템 임시 폴더에 PKCS#12 임시 키를 생성하고 빌드가 끝나면 삭제합니다. CI 워크플로도 Release APK 및 SHA-256 체크섬을 14일간 보관합니다.

## 현재 검증 상태

2026년 12월 14일 Vector 로그의 최신 SystemUI 세션에서는 이전 세로 그리드 크기 동기화 NPE가 더 이상 기록되지 않았습니다. 5열 GridStore 동기화와 Samsung 순정 드롭/재정렬 동작이 기록되었습니다. 크기 조절 제스처가 5열 대상 span에 도달했지만, 해당 로그에는 모듈의 resize commit 저장 진단이 없습니다. 따라서 4~8열 전체와 크기 조절 저장은 S10e 실기기에서 추가 검증이 필요합니다.

[포팅 및 DEX 기록](PORTING_NOTES_8_5.md), [기기 테스트 목록](docs/TESTING.md), [빌드 방법](docs/BUILDING.md)을 참고하세요.

## 개인정보

네트워크 권한을 선언하지 않으며 알림 내용을 수집하거나 전송하지 않습니다. 설정은 기기에만 저장되며 LSPosed / Vector의 `xposedsharedprefs`를 통해 SystemUI에 읽기 전용으로 공유됩니다. [PRIVACY.md](PRIVACY.md)를 참고하세요.

## 라이선스

GPL-3.0. [LICENSE](LICENSE)를 참고하세요. 본 프로젝트는 삼성과 제휴하지 않은 독립 프로젝트입니다.

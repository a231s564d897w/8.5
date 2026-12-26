# One UI 8.5 퀵 설정 그리드

**One UI 8.5 (Android 16)** 전용 LSPosed / Vector 모듈입니다. 순정 세로 퀵 설정 그리드의 기본 **4열**을 **4, 5, 6, 7, 8열** 중에서 선택할 수 있도록 확장합니다.

## 대상

One UI 8.5 (Android 16) SystemUI DEX 계약(`com.android.systemui`)을 기준으로 개발되었습니다. 다른 One UI 버전, 펌웨어 빌드 또는 기기와의 호환성은 확인되지 않았습니다.

## 변경하는 기능

- 세로 Quick Settings Compose 그리드 렌더러에 선택한 열 수를 전달합니다.
- 편집 포커스 그리드에도 동일한 열 수를 적용합니다.
- Samsung `GridStore`의 실시간 경계 및 세로 재정렬 경로를 선택한 너비와 현재 행 수에 맞춥니다.
- 타일 크기 조절 제한과 span 검증을 선택한 그리드 너비(최대 8열)까지 확장합니다.
- 기본값은 4열입니다. 설정이 없거나 읽히지 않으면 순정 4열을 유지합니다.

**타일 순서, 추가/삭제, 편집 트랜잭션, 저장 및 잘못된 드롭의 롤백은 Samsung 순정 기능이 계속 담당합니다.** 별도 타일 저장소나 대체 편집기를 만들지 않습니다.

## 설정 앱

모듈 설정 화면은 Material 3 테마를 사용합니다. 지원 기기에서는 동적 색상을 적용하고, 라이트/다크 모드, 4~8열 선택 버튼, 애니메이션 그리드 미리보기, 상태 카드, Material 초기화/재시작 동작을 제공합니다. 이 변경은 **모듈 설정 앱에만** 적용되며 Samsung SystemUI 자체의 디자인은 변경하지 않습니다.

## 의도적으로 제외한 기능

이 프로젝트는 태블릿용 원본 기능을 유지하지 않습니다. 듀얼 셰이드, 알림 카드 레이아웃, 2열 알림, 배경 블러, 태블릿 패널 너비, 가로 그리드 편집, 타일 박스 내부 레이아웃, 태블릿 UI 확대 훅을 설치하지 않습니다. 가로 Quick Settings는 Samsung 순정 동작을 유지합니다.

Xposed 적용 범위는 `com.android.systemui`만 포함합니다.

## 설치

1. [main의 최신 성공 **Android Release APK** 워크플로](https://github.com/a231s564d897w/8.5/actions/workflows/android-release.yml)에서 `app-release.apk`와 SHA-256 체크섬을 다운로드해 설치합니다.
2. LSPosed 또는 Vector에서 **One UI 8.5 퀵 설정 그리드**를 활성화하고 **System UI**(`com.android.systemui`) 스코프를 확인합니다.
3. 앱을 열어 4~8열을 선택합니다.
4. **System UI 재시작**을 누르고 확인합니다.

재시작 버튼은 사용자가 명시적으로 확인한 경우에만 루트를 사용합니다. 훅 자체는 루트를 요청하지 않습니다.

## CI 서명 안내

CI 및 로컬 릴리스 빌드는 저장소에 포함된 공용 AOSP 개발용 `testkey`(`ci/signing/`)로 서명하며, 고정된 Git blob ID 및 인증서 SHA-256 지문을 검증합니다. 모든 빌드가 동일한 서명 인증서를 사용하므로, 새 빌드를 앱 삭제나 설정 초기화 없이 덮어쓰기 업데이트할 수 있습니다. AOSP `testkey`는 공개된 개발용 키이며 상용 프로덕션 키가 아닙니다.

## 빌드

JDK 17, Android SDK platform 36, Build Tools 36.0.0 및 Gradle 의존성을 받을 네트워크 연결이 필요합니다.

```bash
python3 scripts/check_scope.py
bash scripts/build-release.sh
```

자세한 내용은 [docs/BUILDING.md](docs/BUILDING.md)를 참고하세요.

## 현재 상태

시각적으로는 세로 퀵 설정 그리드 열 수를 4~8열로 변경할 수 있습니다. 타일 이동, 크기 조절, 편집기 종료 및 SystemUI 재시작 이후 영구 저장 등 실제 동작은 실기기에서 아직 **검증되지 않았습니다**.

[기술 포팅 노트](PORTING_NOTES_8_5.md), [기기 테스트 목록](docs/TESTING.md), [빌드 방법](docs/BUILDING.md)을 참고하세요.

## 개인정보

네트워크 권한을 선언하지 않으며 알림 내용을 수집하거나 전송하지 않습니다. 설정은 기기에만 저장되며 LSPosed / Vector의 `xposedsharedprefs`를 통해 SystemUI에 읽기 전용으로 공유됩니다. [PRIVACY.md](PRIVACY.md)를 참고하세요.

## 라이선스

GPL-3.0. [LICENSE](LICENSE)를 참고하세요. 본 프로젝트는 삼성과 제휴하지 않은 독립 프로젝트입니다.

[Tab Quick Panel](https://github.com/hyeok-yoo/oneui-tab-quickpanel) v0.2.1(Copyright © 2026 Hyeok Yoo)을 바탕으로 2026-12-14부터 One UI 8.5용으로 수정했습니다.

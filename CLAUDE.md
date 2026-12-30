# spotify-widget

Spotify 재생을 조작하는 Android 홈 화면 위젯 앱 (Kotlin). 기능 설명은 `README.md`에 있다.

- 빌드: `./gradlew assembleDebug` (Windows는 `gradlew.bat assembleDebug`)
- 푸시하면 GitHub Actions가 APK를 빌드한다.

## 기기 간 작업 이어가기

회사 PC와 노트북에서 번갈아 작업한다. 코드는 GitHub로, 진행 상황은 `PROGRESS.md`로 이어간다.

### "작업 시작"이라고 하면
1. `git status`로 커밋하지 않은 변경이 있는지 확인한다. 있으면 먼저 알리고 어떻게 할지 묻는다.
2. `git fetch` 후 `PROGRESS.md`와 원격 브랜치를 보고 이어갈 브랜치로 바꾼 뒤 `git pull --ff-only`를 한다. 어느 브랜치인지 불분명하면 묻는다.
3. `PROGRESS.md`를 읽고 지난 작업과 다음 할 일을 짧게 요약한다.

### "작업 마무리"라고 하면
1. `PROGRESS.md`의 현재 상태, 다음 할 일, 주의할 점을 갱신한다.
2. 변경 파일을 확인하고 커밋한 뒤 현재 작업 브랜치에 푸시한다. `main`에 있으면 작업 브랜치를 만들어 푸시한다.
3. 푸시한 브랜치 이름과 결과를 알린다.

### 지킬 것
- 강제 푸시를 하지 않는다. 충돌이 나면 임의로 버리지 말고 묻는다.
- 비밀번호, 토큰, 서명 키, `local.properties`, 빌드 결과물은 커밋하지 않는다.
- 이 저장소는 공개다. `PROGRESS.md`와 커밋 메시지에 회사 정보나 개인정보를 적지 않는다.

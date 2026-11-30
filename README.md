# spotify-widget

홈 화면에서 Spotify 재생 중인 곡을 보고 조작하는 Android 위젯 앱입니다.

## 기능

- 앨범 아트, 제목, 아티스트 표시, 앨범 아트 색에 맞춘 배경
- 이전 곡 / 재생·일시정지 / 다음 곡 버튼
- 위젯 크기에 맞춰 버튼, 앨범 아트, 글자 크기 자동 조절 (Android 12 이상)
- 다른 앱(YouTube 등)에서 재생이 시작되면 Spotify 자동 일시정지 (앱에서 켜고 끌 수 있음)
- 앨범 아트나 제목을 누르면 Spotify 열기

Spotify 공식 API가 아니라 Android 미디어 세션을 사용하므로 Spotify 개발자 등록이나 로그인이 필요 없습니다.
대신 앱을 처음 열었을 때 **알림 접근 권한**을 허용해야 합니다(재생 정보 읽기에만 사용).

요구 사항: Android 8.0(API 26) 이상

## APK 빌드

- GitHub Actions의 **Build Spotify Widget APK** 작업을 실행하면 Artifacts의 `SpotifyWidget-debug`에서 APK를 받을 수 있습니다.
- 로컬: `./gradlew assembleDebug` → `app/build/outputs/apk/debug/app-debug.apk`

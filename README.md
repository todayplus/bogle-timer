# 보글타이머

계란·라면·고구마·감자·옥수수·만두·브로콜리·파스타 시간을 맞춰 주는 주방 타이머입니다.

- 웹앱: https://todayplus.github.io/bogle-timer/
- 안드로이드 앱(APK): https://github.com/todayplus/bogle-timer/releases/download/android/bogle-timer.apk

## 기능

- 익힘 정도별 시간, 삶는 방법, 라면 물 양 계산과 레시피
- 동시 완성: 여러 음식이 같은 시각에 끝나도록 넣을 때를 알림
- 내 레시피: 단계별 시간을 적어 저장
- 음성 명령: "라면 시작", "1분 더", "알람 꺼", "얼마나 남았어"
- 고도 보정: 300m부터 1,500m마다 25%씩 시간을 늘림
- 다중 타이머, 인터벌, 스톱워치

## 구조

- `index.html`: 앱 전체. 고쳐 올릴 때 `sw.js`의 버전 숫자도 올립니다.
- `android/`: 같은 화면을 담은 안드로이드 앱. main에 올리면 GitHub Actions가 APK를 다시 만듭니다.
- 저장소 비밀값 `ANDROID_KEYSTORE_B64`, `ANDROID_KEYSTORE_PASS`에 서명 키를 넣으면 덮어쓰기 업데이트가 됩니다.

기록과 레시피는 사용자 기기 안에만 저장됩니다.

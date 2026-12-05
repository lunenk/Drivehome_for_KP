# KP용 Drivehome 구현 및 검증 기록

작업: Codex, 2026-12-05 KST.

## 기준과 버전

| 구성 | 기준 |
| --- | --- |
| Drivehome | lunenk/DL3-DriveHome v1.1.0-beta.8, `4bf56637dcb596989c0bebe1a4f72f41601f4d15` |
| Korea Projection | StopDragon/korea-projection v1.8.2, `8ac5bee` |
| KP용 표시 버전 | 1.1.2 |
| APK / NEMESIS package-version | 1.1.2 / 1.1.2 |
| APK versionCode | 32 |
| 앱 / 패키지 ID | kr.drive.home (기존 설정과 업데이트 경로 유지) |
| APK 인증서 SHA-256 | 2851e9bb4e82b5aea7aec30a0c0078efa55d2c67ae88f28e708630cc6c55f018 |

앱 업데이트 버전과 KP 모드 버전, HMG-API의 재등록 버전은 서로 별개다. KP의 모드나 패키지 등록 정보를 다시 쓰지 않는다. NEMESIS 설치 제한 1.17.1을 보존하며, KP 1.8.2 자체의 요구 조건 1.17.2/HMG-API 1.1.0을 별도로 안내한다.

## 읽기 계약

신규 설치 훅이 `ro.build.product`를 한 번 읽고 차종 디렉터리와 기본 배경 ID를 기록한다. 조회 실패도 기록한다. 앱은 이 기록만 사용한다. 이전 버전에 차량 기록이 없는 상태로 업데이트하면 ‘내 차량’은 미확인으로 표시되고 제조사 메뉴에서 배경을 고를 수 있다. 이번 버전부터 다음 업데이트로 넘어갈 때는 제거 훅이 설치 기록과 사용자가 고른 배경 ID를 전달한다. 이 훅이 없는 구버전에서 NEMESIS가 앱 데이터를 지우면 이전 배경 선택을 복원할 수 없다.

`assets/kp-status.sh`를 NEMESIS root 채널에서 실행해 KP의 접근 제한된 부팅 기록을 읽는다. KP 스크립트를 source하거나 실행하지 않고, KP 파일·USB·드라이버·우선순위에 쓰지 않는다. 외부 명령은 KP에 포함된 BusyBox의 ps/awk/readlink/sha1sum만 사용한다. 나머지는 mksh 내장 명령이다.

- `svc.start` 부팅 ID와 현재 `/proc/sys/kernel/random/boot_id`를 대조한 뒤 `dongle.state`를 사용한다.
- `dg.plugagain`, `dongle.seen1`, `dg.ladder`도 현재 부팅만 인정한다.
- KP hostapd의 명령 위치와 설정 경로를 확인한다. KP dnsmasq PID 기록은 부팅 ID, 프로세스 이름, 비좀비 상태를 함께 검사한다.
- AA는 `korea-projection-hint.txt`의 이번 부팅 `aa=ok`와 살아 있는 KP 서비스/AP를 함께 요구한다. `aa_ready`와 `sys.kp.aa_ap`는 연결 증거로 쓰지 않는다.
- CarPlay는 실제 TCP 7000 ESTABLISHED 또는 원본 런처의 OEM 프로젝션 사용 가능 모드로 확인한다. Bluetooth 페어링, TCP LISTEN만으로 연결됐다고 하지 않는다. 유선 프로젝션도 사용자의 ‘모든 연결 정상’ 대상이다.
- KP UI의 상태 파일은 Launch 후 감시 시간에 의존해 갱신되므로 상태 수집의 원본으로 쓰지 않는다.
- 샘플 수집 시각·완료 표시를 검사하며, IPC 실패/타임아웃/알 수 없는 상태는 정상으로 올리지 않는다.
- 기본 동글 AP, 기존에 저장한 순정 AP 선택은 보존한다.

공식 소스 근거: [hotspot.sh](https://github.com/StopDragon/korea-projection/blob/v1.8.2/nemesis-pkg/korea.projection/svc/hotspot.sh)의 `dg_kv`, `dg_seen`, `our_dhcp_on`, `hint_write`, `dg_status_push`. 재장착 시 물리적 존재 판정에 쓰는 VID:PID 해시 네 개는 공개된 `DG_USB_OK` 값이다. 드라이버 지원 목록을 바꾸는 기능이 아니다.

## 안전 안내와 실행 수명

수신 준비를 기다린 뒤 오류·무응답에서만 재시도한다. 정상 응답/다른 factory82 패키지에 위임/시간 초과/옵션 해제/서비스 종료 중 하나면 작업을 끝낸다. 자기가 띄운 `service call` 프로세스만 3초 제한으로 종료할 수 있으며 순정 factory 서비스나 내비 프로세스를 죽이지 않는다. 성공 뒤 전송 스레드는 종료되고 다음 QuickBoot를 감지하는 Watch만 남는다. 일반 화면 켜짐은 새 주행으로 취급하지 않는다.

`Parcel(00000000...)`은 실제 화면 닫힘을 직접 확인하는 API가 아니다. 이를 실차 성공으로 기록하지 않는다. 자동 CarPlay 복귀는 이식하지 않았다. `startPhone`은 사용자가 폰 프로젝션 타일/선택 메뉴를 누르는 경로에서만 호출된다.

## 자동 검사

- JVM 검사 176개. AP 상태 37개, 시계 6개, 인사·날씨 35개, 연결 15개, 안전 안내 23개, 분할 화면 42개, CPU/메모리 13개, 루트 명령 5개.
- 실제 KP 수집 스크립트를 임시 `/proc`·USB·KP 파일로 실행: **10개 시나리오**, mksh와 dash 각각 통과. 입력 트리 해시를 대조해 읽기 작업이 파일을 바꾸지 않음을 검사한다. 호스트 BusyBox 사용이며 차량 ARM 바이너리를 실행한 검사는 아니다.
- 설치 직후 `skip`, 정상 부팅·다른 부팅 기록, 재부팅 후 이전 AA/PID 기록, 드라이버 보호, 좀비, 서비스 중단, AP만 정상, CP/AA 연결, 분리→재장착 상태를 가짜 환경에서 검사한다.
- 실제 안전 안내 셸을 mksh에서 실행: 성공 응답 뒤 1초 미만 종료, 무응답 sender 3초 종료 확인. 자체 제한시간 감시 셸만 강제 종료하며 순정 서비스는 대상이 아니다.
- Android API 19 전체 APK 빌드, 기존 인증서와 Android 4.4용 v1 서명 검사.
- 최종 USB 해시, 중첩 NEMESIS ZIP의 단독본 일치, APK 바이트 일치, 버전/ID/depends/설명 길이 제한, beta.8 폰트·배경·레이아웃·분할 화면 패키지 바이트 보존을 검사한다.
- 빌드는 기존 비공개 키만 사용한다. CI는 새 키 없이 컴파일하고 커밋된 최종 서명 USB를 검사한다.

명령:

```sh
TEST_BUSYBOX=/path/to/busybox TEST_SHELL=/path/to/mksh python3 tests/kp_probe_test.py
BUILD_TOOLS=/path/to/build-tools/35.0.0 python3 tools/verify_kp_release.py
```

## 아직 필요한 실차 확인

실차/헤드유닛 연결과 Android 에뮬레이터가 없어 다음 항목을 실제 수행했다고 주장하지 않는다.

1. 기존 beta.8 위 업데이트 직후와 재부팅 후 앱 버전·설정 유지, KP 정상 유지.
2. KP 정상 시작, 동글 분리·재장착, 드라이버 보호, CP/AA 각각 연결/해제 때 아이콘·알림.
3. 안전 안내의 첫 호출 시점, 정상 응답 뒤 실제 닫힘, 실패 재시도, QuickBoot 재개, 순정 내비 동작 유지.
4. 프로필 이름 길게 누르기, 작은 화면에서 팝업/문구와 On/Off 조작, 홈 우측 하단 오버레이 배치.
5. 팝업 닫기, Off, 홈 이탈 때 수집 종료; 재시작 시 On 보존 및 CPU 첫 표본 초기화.
6. 주행 중 사용자가 선택한 라디오를 Drivehome이 자동 전환하지 않는지 확인.

구현 완료, 서명 배포물 생성, GitHub 릴리스 게시, 실차 확인은 서로 구분한다. 이 작업은 릴리스 게시나 main 자동 머지를 하지 않는다.

## 1.1.2 설치 오류 재현 (2026-12-05, Codex)

차량 사진의 `identify-vehicle.sh` / `preinstall failed rc=127`와 같은 실패를 Android 4.4.2 ARM 게스트에서 재현했다. AOSP 셸과 Palisade 펌웨어 mksh 모두 `printf: not found`를 반환한다. NEMESIS 1.17.2의 `run_script()`는 `/system/bin/sh`로 훅을 실행한다. 두 훅의 `printf`를 제한된 카탈로그 ID에 대한 `echo`로 바꾸었다.

- 펌웨어 mksh SHA256: `fd474037e5ae14aa95cf35b4503872d863b9e03141604f46cb470da4d65a61a3`.
- 원본 식별·보존 훅 각각 127 실패, 수정본 K5/팰리세이드 매핑·미지원 차종·선택 배경 보존·재실행·구버전 미확인 처리 성공. 차량 속성은 테스트에서 주입했다.
- 호스트 설치 수명 테스트 108개 공식 펌웨어 행 통과. CI에서도 mksh를 사용하고 `printf` 사용을 실패시키도록 회귀 조건을 추가했다.
- 타 차종 K5 표시 원인은 미확정이다. KP 코드의 기본값은 `horizon`/미확인이고, DL3판 `Wallpaper.vehicleSelection()`은 `k5_dl3`를 반환한다. 실제 설치본·차종·속성을 확인하기 전에는 매핑이나 보존 정책을 바꾸지 않았다.
- 이미 설치된 구버전의 제거 훅 실패는 새 버전 훅으로 소급 수정되지 않는다. 이번 사진은 새 패키지의 사전 설치 실패이며, 실차 재설치는 별도 확인이 필요하다.

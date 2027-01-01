# DEV17 얼굴 임베딩 모델 — 출처 · 라이선스 · 검증 정보

Photo-Lab `DEV17`의 온디바이스 `인물 묶기` 기능은 얼굴 검출에 기존 ML Kit Face Detection(번들 모델,
`com.google.mlkit:face-detection:16.1.7`)을, 얼굴 임베딩에 아래 공개 경량 TFLite 모델 1개를 사용합니다.
모델은 APK 안에 번들되며 실행 중 어떤 네트워크 요청도 하지 않습니다(앱 권한 `INTERNET` 0).

## 번들 모델

| 항목 | 값 |
|---|---|
| 에셋 경로 | `app/src/main/assets/face/intel0095_float32.tflite` |
| 파일 크기 | 4,500,984 bytes (4.3 MiB) |
| SHA-256 | `0dd1addf3b165e61b1f1a1a957eeeaf1b9ce0c33472d48faa52b92a4fc9a83a0` |
| 원본 모델 | Intel OpenVINO Open Model Zoo `face-reidentification-retail-0095` (OMZ release 2023.0) |
| 제작 | Intel Corporation |
| 아키텍처 | MobileNet V2 스타일 + Squeeze-Excitation + PReLU, 256차원 임베딩 |
| 입력 | `float32[1, 128, 128, 3]`, NHWC, RGB를 `[-1, 1]`로 정규화 (`(c / 127.5) - 1`) |
| 출력 | `float32[1, 256]` (L2 정규화되지 않음 → 앱에서 L2 정규화 후 코사인 유사도 사용) |
| 양자화 | 없음 (float32) |
| 라이선스 | **Apache License 2.0** — 코드(open_model_zoo, 학습 코드 `grib0ed0v/face_recognition.pytorch`)와 배포 가중치(`model.yml`의 `license: open_model_zoo LICENSE`) 모두 Apache-2.0 |
| 라이선스 전문 | `licenses/Apache-2.0.txt` |
| 파일 변조 | 없음 — 배포 릴리스의 바이트를 그대로 사용 (SHA-256 일치 확인) |

### 다운로드 출처 (재현 가능)

- 배포 릴리스: `https://github.com/hugocornellier/face_detection_tflite/releases/tag/models-v2`
  → asset `intel0095_float32.tflite`
  (`https://github.com/hugocornellier/face_detection_tflite/releases/download/models-v2/intel0095_float32.tflite`)
- 미러: `https://huggingface.co/hugocornellier/face_detection_tflite-models` (commit `96674022f2dc9166b940e19d17408c50b320bb6a`)
- 릴리스 노트의 SHA-256(`0dd1addf3b165e61b1f1a1a957eeeaf1b9ce0c33472d48faa52b92a4fc9a83a0`)와 다운로드 파일의 SHA-256이 일치함을 확인.
- 앱은 시작 시(스캔 시작 시) 에셋 바이트의 SHA-256을 `FaceGrouper.MODEL_SHA256`과 대조하고, 다르면
  `얼굴 모델 파일 검증 실패`로 중단합니다. JVM 단위 테스트 `FaceModelAssetTest`도 같은 값을 CI에서 검사합니다.

### 이 모델의 변경 이력 (배포자의 변환 — Apache-2.0 4(b) 고지)

배포자(`hugocornellier/face_detection_tflite`)가 Intel의 PyTorch 학습 체크포인트
`Mobilenet_se_focal_121000.pt`에서 변환했습니다: 입력 래퍼가 RGB `[-1, 1]`(NHWC)을 체크포인트가 기대하는
RGB/255로 매핑하고, ONNX(opset 17)를 거쳐 float32 TFLite(builtin ops만)로 변환했습니다. 가중치 자체는
변경되지 않았고, OpenVINO IR(2023.0, FP32)과의 출력 코사인 유사도는 LFW 얼굴 크롭에서 0.99994 이상으로
보고되어 있습니다. Photo-Lab은 이 파일을 수정하지 않고 그대로 번들합니다.

### 원 라이선스 고지 (배포 릴리스 NOTICE 발췌)

```
intel0095_float32.tflite
    face-reidentification-retail-0095, Copyright Intel Corporation,
    from the OpenVINO Open Model Zoo
    (https://github.com/openvinotoolkit/open_model_zoo,
    models/intel/face-reidentification-retail-0095, model files of
    release 2023.0), licensed under the Apache License, Version 2.0
    (https://www.apache.org/licenses/LICENSE-2.0).
```

### 학습 데이터 주의사항

Intel은 학습 데이터를 명시하지 않았습니다. 체크포인트의 분류기 헤드가 VGGFace2의 신원 수와 같은
9,131 클래스이므로 VGGFace2로 추정됩니다(VGGFace2는 2019년 "commercial/research purposes under
CC BY-SA 4.0"으로 공개되었고 현재 배포 페이지가 내려갔습니다). Apache-2.0 가중치 라이선스상 상업적 사용은
허용되지만, ShareAlike 조항이 학습된 가중치까지 미치는지는 법률 해석이 필요한 사안입니다. 개인 사진 정리를
위한 로컬 실행(온디바이스, 서버 전송 없음) 용도로만 사용합니다.

### 생체 정보 관련

얼굴 임베딩은 생체 정보입니다. Photo-Lab은 임베딩과 인물 이름을 **기기 내부 앱 전용 저장소
(`filesDir/face_cluster_cache.json`)에만** 저장하고, 서버·외부 저장소로 보내지 않습니다(앱에 `INTERNET`,
`ACCESS_NETWORK_STATE` 권한 없음). 얼굴 원본 크롭 이미지도 저장하지 않으며, 아바타는 사진을 표시할 때마다
MediaStore 썸네일에서 그때그때 잘라 보여줍니다. 사용자가 `기록 초기화`를 실행하면 얼굴 캐시도 함께 삭제됩니다.

### 검토 후 제외한 대안

- `mobilefacenet.tflite` (sirius-ai/MobileFaceNet_TF, InsightFace MS1M-V2 학습): 배포 문서에
  **non-commercial research use only**로 명시되어 있어 채택하지 않았습니다.
- InsightFace `buffalo_l` / ArcFace ONNX 모델: 비상업 연구 전용 + ONNX 런타임 필요 + 90MB 이상으로 제외.

## 임계값 보정 근거 (2026-01-01, 개발 환경 측정)

Wikimedia Commons 공개 인물 사진 21장(4명: Obama 6, Biden 5, Macron 5, Musk 5)에서 YuNet으로 얼굴을
검출하고, 앱과 같은 눈 랜드마크 정렬(ArcFace 112 템플릿을 128로 확대) → intel0095 임베딩으로 코사인
유사도를 측정했습니다.

- 같은 사람 쌍 45개: 최소 0.329 · 중앙값 0.767 · 최대 0.985 (0.6 이상 39/45)
- 다른 사람 쌍 165개: 최대 0.209 · 평균 0.031
- Greedy Centroid 클러스터링(임계값 0.58): 5개 클러스터(정답 4명), 순도 1.000 — 다른 사람이 섞이는
  오병합 0건. 같은 사람 쌍 병합률 87%(0.58 기준).

→ 기본 임계값 **0.58**은 다른 사람 오병합 여지(최대 0.209)를 크게 남기면서 같은 사람의 대부분을 묶는 값으로
확인했습니다. 화면에서 `넓게 0.45` / `기본 0.58` / `엄격 0.68`으로 바꿔 즉시 다시 묶을 수 있습니다(임베딩은
재사용하므로 재추론 없음).

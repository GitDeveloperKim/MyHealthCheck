"""
한식 사진 분류 모델 학습 → TFLite 변환 (MyHealthCheck 2차 8단계, README "직접 학습한 모델로 바꾸기").

사용 (PC 또는 Google Colab, Python 3.9~3.11 + TensorFlow 2.15):
    pip install "tensorflow==2.15.1" "numpy<2" pillow
    python train_food_classifier.py --data DATA_DIR --out OUT_DIR

DATA_DIR 폴더 구성 (폴더 하나 = 음식 하나, 폴더 이름은 앱 음식 목록 foods_kr.json 의 코드):
    DATA_DIR/
      F006/    0001.jpg 0002.jpg ...   (비빔밥)
      F045/    ...                     (김치찌개)
      F036/    ...                     (떡볶이)
    - 폴더 이름에 한글을 쓰지 않는다 (Windows 의 TensorFlow 가 한글 폴더 이름을 읽지 못함). 코드 뒤에 영어는 붙여도 됨: F006_bibimbap
    - 음식마다 사진 200장 이상 권장 (적을수록 정확도가 떨어짐).
    - 목록에 없는 음식은 foods_kr.json 에 새 코드(F150 …)로 먼저 추가하고 폴더 이름에 그 코드를 쓴다.

결과 (OUT_DIR) — 앱의 app/src/main/assets/food_model/ 에 그대로 복사:
    food_kr.tflite   모델 (입력 1×224×224×3 float 0~255, 출력 1×음식 수 확률)
    labels.txt       출력 순서대로의 폴더 이름
    label_map.json   폴더 이름 → 음식 코드, 모델 파일 이름, 입력 범위
"""
import argparse
import json
import os
import re

import tensorflow as tf

IMG = 224


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--data", required=True, help="음식별 폴더가 들어 있는 폴더")
    ap.add_argument("--out", required=True, help="결과 파일을 둘 폴더")
    ap.add_argument("--epochs", type=int, default=8, help="1단계: 위에 붙인 분류 층만 학습")
    ap.add_argument("--fine-tune-epochs", type=int, default=8, help="2단계: 사전학습 모델 윗부분까지 조금씩 학습")
    ap.add_argument("--batch", type=int, default=32)
    ap.add_argument("--weights", default="imagenet", help="사전학습 가중치 (imagenet). 시험 실행만 할 때는 none")
    args = ap.parse_args()

    common = dict(validation_split=0.2, seed=42, image_size=(IMG, IMG), batch_size=args.batch, label_mode="int")
    train = tf.keras.utils.image_dataset_from_directory(args.data, subset="training", **common)
    val = tf.keras.utils.image_dataset_from_directory(args.data, subset="validation", **common)
    class_names = train.class_names
    bad = [n for n in class_names if not re.match(r"^F\d{3}(_[A-Za-z0-9-]+)?$", n)]
    if bad:
        raise SystemExit(f"폴더 이름은 'F006' 또는 'F006_bibimbap' 처럼 음식 코드로 시작해야 합니다 (한글 X): {bad}")
    print(f"음식 {len(class_names)}가지: {class_names}")

    # 사진 늘리기(좌우 뒤집기 · 살짝 돌리기 · 확대 · 밝기): 학습 때만, 모델에는 넣지 않는다
    augment = tf.keras.Sequential([
        tf.keras.layers.RandomFlip("horizontal"),
        tf.keras.layers.RandomRotation(0.08),
        tf.keras.layers.RandomZoom(0.15),
        tf.keras.layers.RandomContrast(0.15),
    ])
    auto = tf.data.AUTOTUNE
    train = train.map(lambda x, y: (augment(x, training=True), y), num_parallel_calls=auto).prefetch(auto)
    val = val.prefetch(auto)

    # 전이학습: ImageNet 으로 미리 학습된 MobileNetV3 (Apache 2.0) 위에 음식 분류 층만 새로 붙인다.
    # include_preprocessing=True → 입력은 0~255 그대로 (앱의 label_map.json "float_input_range": [0, 255])
    base = tf.keras.applications.MobileNetV3Large(
        input_shape=(IMG, IMG, 3), include_top=False, include_preprocessing=True,
        weights=None if args.weights == "none" else args.weights,
    )
    base.trainable = False
    inputs = tf.keras.Input((IMG, IMG, 3))
    x = base(inputs, training=False)
    x = tf.keras.layers.GlobalAveragePooling2D()(x)
    x = tf.keras.layers.Dropout(0.2)(x)
    outputs = tf.keras.layers.Dense(len(class_names), activation="softmax")(x)
    model = tf.keras.Model(inputs, outputs)

    metrics = ["accuracy", tf.keras.metrics.SparseTopKCategoricalAccuracy(k=3, name="top3")]
    model.compile(tf.keras.optimizers.Adam(1e-3), "sparse_categorical_crossentropy", metrics=metrics)
    model.fit(train, validation_data=val, epochs=args.epochs)

    # 2단계: 사전학습 모델의 윗부분 40개 층만 풀어서 아주 작은 학습률로 다듬기
    if args.fine_tune_epochs > 0:
        base.trainable = True
        for layer in base.layers[:-40]:
            layer.trainable = False
        model.compile(tf.keras.optimizers.Adam(1e-5), "sparse_categorical_crossentropy", metrics=metrics)
        model.fit(train, validation_data=val, epochs=args.fine_tune_epochs)

    loss, acc, top3 = model.evaluate(val)
    print(f"검증: 1순위 정답률 {acc:.1%} · 후보 3개 안에 정답 {top3:.1%}")

    # TFLite 변환 (가중치를 8비트로 줄여 파일 크기 약 1/4, 입력 · 출력은 float 그대로)
    converter = tf.lite.TFLiteConverter.from_keras_model(model)
    converter.optimizations = [tf.lite.Optimize.DEFAULT]
    tflite = converter.convert()

    os.makedirs(args.out, exist_ok=True)
    with open(os.path.join(args.out, "food_kr.tflite"), "wb") as f:
        f.write(tflite)
    with open(os.path.join(args.out, "labels.txt"), "w", encoding="utf-8") as f:
        f.write("\n".join(class_names) + "\n")
    label_map = {
        "model": "food_kr.tflite",
        "labels": "labels.txt",
        "float_input_range": [0, 255],
        "note": f"직접 학습한 한식 모델 ({len(class_names)}가지). 검증 1순위 {acc:.1%}, 3개 안 {top3:.1%}",
        "map": {name: [name[:4]] for name in class_names},  # 폴더 이름 → 음식 코드
    }
    with open(os.path.join(args.out, "label_map.json"), "w", encoding="utf-8") as f:
        json.dump(label_map, f, ensure_ascii=False, indent=1)
    print(f"저장: {args.out} (food_kr.tflite {len(tflite) / 1e6:.1f}MB, labels.txt, label_map.json)")


if __name__ == "__main__":
    main()

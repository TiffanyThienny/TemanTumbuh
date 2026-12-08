# ADR 0020: On-device object detection in the parent Android app

Status: accepted for the explicitly requested TT-014 implementation.

Use Google's pre-trained COCO EfficientDet-Lite0 INT8 model with MediaPipe Tasks Vision on CPU. The Android app bundles the version 1 model and runs inference locally. This scope requires no dataset download, training, or fine-tuning. The detector recognizes the 80 named COCO classes. Detections are approximate and can miss or misclassify objects.

The live detector uses the existing signed-in camera entry, an explicit activation action, and Android camera permission. The biometric and app PIN gate remains separate work under TT-012. Gesture and the manual object demo remain labelled simulations. The live camera frames and detected results stay in memory. They are neither stored nor sent to the backend. The sound switch controls Android text-to-speech using the selected app language.

Model: [Google MediaPipe EfficientDet-Lite0 INT8 v1](https://storage.googleapis.com/mediapipe-models/object_detector/efficientdet_lite0/int8/1/efficientdet_lite0.tflite). SHA-256: `0720bf247bd76e6594ea28fa9c6f7c5242be774818997dbbeffc4da460c723bb`. Google publishes the model as an Apache-2.0 artifact in its [LiteRT model catalog](https://huggingface.co/litert-community/MediaPipe-ObjectDetector-EfficientDet-Lite0).

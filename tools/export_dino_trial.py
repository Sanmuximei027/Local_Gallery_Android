"""Expose DINOv2-S/14 block 6 patch features and final CLS in one FP32 graph."""
import hashlib
from pathlib import Path

import onnx
from onnx import TensorProto, helper


# Xenova/dinov2-small @ c2bb04a51fab207c420665f1946016107bffc701 / onnx/model.onnx
root = Path(__file__).resolve().parents[1] / ".gradle" / "dino-phase1"
source = root / "original.onnx"
with source.open("rb") as stream:
    digest = hashlib.file_digest(stream, "sha256").hexdigest()
if digest != "83141175ec78b4ff9a2bb58a4c7c264ba0054d1c2e122e5a8114b79a8d4179ea":
    raise SystemExit("Original DINOv2-S/14 SHA-256 mismatch")

model = onnx.load(source)
graph = model.graph
# Input to the seventh block, normalized per token before the learned scale and bias.
patches = "/encoder/layer.6/norm1/Div_output_0"
if not any(patches in node.output for node in graph.node):
    raise SystemExit("Missing block 6 output")
graph.input[0].CopyFrom(helper.make_tensor_value_info("pixel_values", TensorProto.FLOAT, [1, 3, 224, 224]))
graph.initializer.append(helper.make_tensor("cls_index", TensorProto.INT64, [], [0]))
graph.node.append(helper.make_node("Gather", ["last_hidden_state", "cls_index"], ["content"], axis=1))
graph.output[0].CopyFrom(helper.make_tensor_value_info("content", TensorProto.FLOAT, [1, 384]))
graph.output.append(helper.make_tensor_value_info(patches, TensorProto.FLOAT, [1, 257, 384]))
onnx.checker.check_model(model)
data = model.SerializeToString(deterministic=True)
(root / "model.onnx").write_bytes(data)
print(len(data), hashlib.sha256(data).hexdigest())

"""CI 用：用 demucs-onnx（MIT，StemSplit/demucs-onnx）导出 htdemucs-6s。
它修复了 vanilla torch.onnx.export 的四个阻塞（复数 STFT→Conv1d 实数核、
segment Fraction→float、pos-embed 随机→0、MHA 融合核→手动 SDPA），
并自带 parity 校验。输入 mix [1,2,343980]，输出 [1,6,2,343980]，
源序 [drums,bass,other,vocals,guitar,piano]，与 App WaveformEngine 完全一致。
"""
import os
from demucs_onnx.export import export_to_onnx

OUT = os.environ.get("OUT", "htdemucs_6s.onnx")

paths = export_to_onnx("htdemucs_6s", OUT, opset=17, parity_check=True, parity_tolerance=1e-3)
print("exported:", paths, flush=True)

# 复核输入/输出形状
import numpy as np
import onnxruntime as ort

sess = ort.InferenceSession(OUT, providers=["CPUExecutionProvider"])
inp = sess.get_inputs()[0]
print("input:", inp.name, inp.shape, flush=True)
dummy = (np.random.RandomState(7).randn(1, 2, 343980).astype(np.float32)) * 0.01
y = sess.run(None, {inp.name: dummy})[0]
print("output:", y.shape, flush=True)
print("size MB:", round(os.path.getsize(OUT) / 1048576, 1), flush=True)
assert tuple(y.shape) == (1, 6, 2, 343980), f"unexpected output shape {y.shape}"
print("VERIFY_PASS", flush=True)
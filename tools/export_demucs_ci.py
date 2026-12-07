"""CI 用：把 htdemucs-6s 导出为固定块 ONNX（输入 [1,2,343980]，输出 [1,6,2,343980]）。
在 GitHub Actions runner（16GB）上运行，本地 4GB 沙箱会 OOM。
"""
import os
import numpy as np
import torch

torch.set_num_threads(4)
from demucs.pretrained import get_model

OUT = os.environ.get("OUT", "htdemucs_6s.onnx")

model = get_model("htdemucs_6s")
if hasattr(model, "models"):
    model = model.models[0]
model.eval().cpu()
print("sources:", model.sources, "sr:", model.samplerate, flush=True)

n = int(7.8 * model.samplerate)  # 343980
rng = np.random.RandomState(7)
dummy_np = rng.randn(1, model.audio_channels, n).astype(np.float32) * 0.01
dummy = torch.from_numpy(dummy_np)
with torch.no_grad():
    ref = model(dummy)
print("eager out:", tuple(ref.shape), flush=True)

exported = False
try:
    torch.onnx.export(
        model, (dummy,), OUT,
        input_names=["mix"], output_names=["stems"],
        opset_version=17, do_constant_folding=True, dynamo=False,
    )
    exported = True
    print("exported legacy", flush=True)
except Exception as e:
    print("legacy failed:", repr(e)[:400], flush=True)
if not exported:
    torch.onnx.export(
        model, (dummy,), OUT,
        input_names=["mix"], output_names=["stems"],
        opset_version=17, dynamo=True,
    )
    print("exported dynamo", flush=True)

import onnx
import onnxruntime as ort

onnx.checker.check_model(onnx.load(OUT))
sess = ort.InferenceSession(OUT, providers=["CPUExecutionProvider"])
inp = sess.get_inputs()[0]
y = sess.run(None, {inp.name: dummy_np})[0]
diff = float(np.abs(y - ref.numpy()).max())
print("onnx OK | input", inp.shape, "| output", y.shape, "| max abs diff", diff, flush=True)
print("size MB:", round(os.path.getsize(OUT) / 1048576, 1), flush=True)
assert y.shape == tuple(ref.shape), "output shape mismatch"
assert diff < 1e-3, f"numerical diff too large: {diff}"
print("VERIFY_PASS", flush=True)
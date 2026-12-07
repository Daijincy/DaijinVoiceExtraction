"""CI 用：把 BS-RoFormer (ep_317_sdr_12.9755) 导出为 4s 固定块 ONNX。
输入 [1,2,176400]，输出人声 [1,1,2,176400]（App 按单轨人声处理，伴奏=混音−人声）。
在 GitHub Actions runner（16GB）上运行。

环境变量：
  MSST_DIR  Music-Source-Separation-Training 仓库根目录
  CKPT      model_bs_roformer_ep_317_sdr_12.9755.ckpt 路径
  OUT       输出 onnx 路径
"""
import os
import sys
import gc
import numpy as np
import torch

torch.set_num_threads(4)

MSST = os.environ["MSST_DIR"]
CKPT = os.environ["CKPT"]
OUT = os.environ.get("OUT", "bs_roformer_vocals_4s.onnx")
CFG = os.path.join(MSST, "configs/viperx/model_bs_roformer_ep_317_sdr_12.9755.yaml")

sys.path.insert(0, MSST)
os.chdir(MSST)
from utils.settings import get_model_from_config

model, _ = get_model_from_config("bs_roformer", CFG)
state = torch.load(CKPT, map_location="cpu", weights_only=False)
if isinstance(state, dict) and "state_dict" in state:
    state = state["state_dict"]
missing, unexpected = model.load_state_dict(state, strict=False)
print("missing:", len(missing), "unexpected:", len(unexpected), flush=True)
assert not missing and not unexpected, "state dict mismatch"
del state
gc.collect()
model.eval().cpu()

n = 4 * 44100  # 176400
rng = np.random.RandomState(7)
dummy_np = rng.randn(1, 2, n).astype(np.float32) * 0.01
dummy = torch.from_numpy(dummy_np)
with torch.no_grad():
    ref = model(dummy)
if isinstance(ref, (list, tuple)):
    ref = ref[0]
print("eager out:", tuple(ref.shape), flush=True)


class Wrap(torch.nn.Module):
    def __init__(self, m):
        super().__init__()
        self.m = m

    def forward(self, x):
        y = self.m(x)
        if isinstance(y, (list, tuple)):
            y = y[0]
        return y


wrap = Wrap(model).eval()
exported = False
try:
    torch.onnx.export(
        wrap, (dummy,), OUT,
        input_names=["mix"], output_names=["vocals"],
        opset_version=17, do_constant_folding=True, dynamo=False,
    )
    exported = True
    print("exported legacy", flush=True)
except Exception as e:
    print("legacy failed:", repr(e)[:400], flush=True)
if not exported:
    gc.collect()
    torch.onnx.export(
        wrap, (dummy,), OUT,
        input_names=["mix"], output_names=["vocals"],
        opset_version=17, dynamo=True, optimize=False,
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
"""CI 用：导出 BS-RoFormer (ep_317_sdr_12.9755) 为 4s 固定块 ONNX。
输入 mix [1,2,176400]，输出人声 [1,1,2,176400]（App 按单轨人声处理）。

难点：BS-RoFormer 内部用 torch.stft/istft（复数），vanilla 导出器不支持。
解法：把 torch.stft/istft 猴补丁成实数 Conv1d/ConvTranspose1d 实现
（normalized=False、hann periodic、center reflect，与模型参数一致），
返回/接受 torch.complex；中段的 view_as_complex + 复数 mask 乘法由 dynamo 分解。
导出前用原始 eager 输出做 parity 校验。
"""
import os
import sys
import gc
import math
import numpy as np
import torch
import torch.nn.functional as F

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

n = 4 * 44100
rng = np.random.RandomState(7)
dummy_np = rng.randn(1, 2, n).astype(np.float32) * 0.01
dummy = torch.from_numpy(dummy_np)
with torch.no_grad():
    ref = model(dummy)
if isinstance(ref, (list, tuple)):
    ref = ref[0]
ref_np = ref.numpy().copy()
print("eager out:", tuple(ref.shape), flush=True)
del ref
gc.collect()

# zero_dc 块 `stft_repr[:,0]=0.` 对复数张量原地赋值 → select_scatter 复数不支持，
# 是 dynamo 分解的唯一阻塞。DC bin（音频直流分量）本就≈0，关闭后听感无差异，
# 下方 parity 仍对照原始（zero_dc=True）模型把关。
model.zero_dc = False

# ── 实数 STFT/ISTFT 猴补丁（normalized=False）─────────────────────────
_orig_stft = torch.stft
_orig_istft = torch.istft


def _kernels(n_fft, win_length, window, normalized):
    nb = n_fft // 2 + 1
    nn = torch.arange(n_fft, dtype=torch.float64)
    w = torch.hann_window(win_length, periodic=True, dtype=torch.float64)
    if win_length < n_fft:
        left = (n_fft - win_length) // 2
        w = F.pad(w, (left, n_fft - win_length - left))
    norm = 1.0 / math.sqrt(n_fft) if normalized else 1.0
    k = torch.arange(nb, dtype=torch.float64).unsqueeze(1)
    ang = 2 * math.pi * k * nn.unsqueeze(0) / n_fft
    cos = (w * torch.cos(ang)) * norm
    sin = (w * -torch.sin(ang)) * norm
    return cos.float().unsqueeze(1), sin.float().unsqueeze(1), w


def _fake_stft(input, n_fft, hop_length=None, win_length=None, window=None,
               center=True, pad_mode="reflect", normalized=False,
               onesided=True, return_complex=None):
    hop = hop_length or n_fft // 4
    wl = win_length or n_fft
    cos, sin, _ = _kernels(n_fft, wl, window, normalized)
    cos = cos.to(input.device)
    sin = sin.to(input.device)
    *other, length = input.shape
    x = input.reshape(-1, 1, length)
    if center:
        x = F.pad(x, (n_fft // 2, n_fft // 2), mode=pad_mode)
    real = F.conv1d(x, cos, stride=hop)
    imag = F.conv1d(x, sin, stride=hop)
    out = torch.complex(real, imag)  # (BN, F, T)
    return out.view(*other, out.shape[-2], out.shape[-1])


def _fake_istft(z, n_fft, hop_length=None, win_length=None, window=None,
                center=True, length=None, normalized=False, onesided=True,
                return_complex=False):
    hop = hop_length or n_fft // 4
    wl = win_length or n_fft
    nb = n_fft // 2 + 1
    nn = torch.arange(n_fft, dtype=torch.float64)
    w = torch.hann_window(wl, periodic=True, dtype=torch.float64)
    if wl < n_fft:
        left = (n_fft - wl) // 2
        w = F.pad(w, (left, n_fft - wl - left))
    norm = 1.0 / math.sqrt(n_fft) if normalized else 1.0
    # normalized=False 的逆变换核：2*w*cos/N（DC/Nyquist 减半）
    inv_norm = (1.0 / n_fft) if not normalized else (1.0 / math.sqrt(n_fft))
    k = torch.arange(nb, dtype=torch.float64).unsqueeze(1)
    ang = 2 * math.pi * k * nn.unsqueeze(0) / n_fft
    inv_cos = 2.0 * (w * torch.cos(ang)) * inv_norm
    inv_sin = -2.0 * (w * torch.sin(ang)) * inv_norm
    inv_cos[0] *= 0.5
    inv_cos[-1] *= 0.5
    inv_sin[0] *= 0.0
    inv_sin[-1] *= 0.0
    inv_cos = inv_cos.float().unsqueeze(1).to(z.device)
    inv_sin = inv_sin.float().unsqueeze(1).to(z.device)

    zr = torch.view_as_real(z)  # (..., F, T, 2)
    *other, freqs, frames, _ = zr.shape
    real = zr[..., 0].reshape(-1, freqs, frames)
    imag = zr[..., 1].reshape(-1, freqs, frames)
    x_cos = F.conv_transpose1d(real, inv_cos, stride=hop)
    x_sin = F.conv_transpose1d(imag, inv_sin, stride=hop)
    x = (x_cos + x_sin)[:, 0]  # (BN, L_pad)
    pad = n_fft // 2 if center else 0
    total = length if length is not None else x.shape[-1] - 2 * pad
    x = x[:, pad:pad + total]
    # OLA(w^2) 包络归一
    win_sq = (w ** 2).float().to(z.device)
    env = torch.zeros(total + n_fft, device=z.device, dtype=torch.float32)
    for i in range(frames):
        s = i * hop
        env[s:s + n_fft] += win_sq
    env = env[pad:pad + total].clamp(min=1e-11)
    x = x / env
    return x.view(*other, total)


torch.stft = _fake_stft
torch.istft = _fake_istft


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
# 先验证猴补丁后的 eager 与原始一致
with torch.no_grad():
    patched = wrap(dummy).numpy()
pd = float(np.abs(patched - ref_np).max())
print("patched-eager vs orig max abs diff:", pd, flush=True)
assert pd < 1e-3, f"real STFT/ISTFT patch incorrect: {pd}"

exported = False
try:
    torch.onnx.export(
        wrap, (dummy,), OUT,
        input_names=["mix"], output_names=["vocals"],
        opset_version=18, dynamo=True, optimize=False,
    )
    exported = True
    print("exported dynamo", flush=True)
except Exception as e:
    import traceback
    print("dynamo failed FULL:", flush=True)
    traceback.print_exc()
    print("repr:", repr(e)[:3000], flush=True)
if not exported:
    print("EXPORT_FAILED_NO_FALLBACK", flush=True)
    sys.exit(1)

import onnx
import onnxruntime as ort

# dynamo 默认存 external data（graph + .data）。合并为单文件（≈647MB < 2GB）
# 供 App 单文件下载/导入/加载。check_model 对大模型会触发 protobuf EncodeError，
# 改用 ort 真实加载 + 推理 + parity 校验。
m = onnx.load(OUT)
onnx.save(m, OUT, save_as_external_data=False)
del m
gc.collect()
data_file = OUT + ".data"
if os.path.exists(data_file):
    os.remove(data_file)

sess = ort.InferenceSession(OUT, providers=["CPUExecutionProvider"])
inp = sess.get_inputs()[0]
y = sess.run(None, {inp.name: dummy_np})[0]
diff = float(np.abs(y - ref_np).max())
print("onnx OK | input", inp.shape, "| output", y.shape, "| max abs diff", diff, flush=True)
print("size MB:", round(os.path.getsize(OUT) / 1048576, 1), flush=True)
assert y.shape == ref_np.shape, "output shape mismatch"
assert diff < 1e-3, f"numerical diff too large: {diff}"
print("VERIFY_PASS", flush=True)
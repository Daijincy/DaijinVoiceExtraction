#!/usr/bin/env python3
"""导出 htdemucs-6s 为 ONNX（波形域，输入 [1,2,N]，输出 [1,6,2,N]）。

依赖：pip install torch demucs onnx
用法：python export_htdemucs6s.py --seconds 7.8 --out htdemucs_6s.onnx
导出后在 App「模型库 → htdemucs-6s → 导入 ONNX」选择该文件。

注意：固定 chunk 长度导出（动态轴对 LSTM 段不友好）；
App 端按 ModelSpec.segmentSec=7.8s 切块，两侧必须一致。
"""
import argparse

import torch
from demucs.pretrained import get_model


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--seconds", type=float, default=7.8)
    parser.add_argument("--out", default="htdemucs_6s.onnx")
    args = parser.parse_args()

    model = get_model("htdemucs_6s")
    model.eval()
    n = int(args.seconds * model.samplerate)
    dummy = torch.randn(1, model.audio_channels, n)

    torch.onnx.export(
        model,
        dummy,
        args.out,
        input_names=["mix"],
        output_names=["stems"],
        opset_version=17,
        do_constant_folding=True,
    )
    print(f"exported {args.out}, input [1,{model.audio_channels},{n}], "
          f"sources order: {model.sources}")


if __name__ == "__main__":
    main()
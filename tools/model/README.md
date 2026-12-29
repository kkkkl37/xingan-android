# 行安 0.5.0 补充分类器

应用内已经包含导出的模型。构建 APK 不需要运行这些 Python 脚本。

## 模型和数据

采用 [Google MediaPipe](https://ai.google.dev/edge/mediapipe/solutions/vision/object_detector) 的 EfficientDet-Lite0 检测框和 EfficientNet-Lite0 区域特征。保留原来 1,000 类 ImageNet 概率和冻结的特征提取器，在第 161 号张量的 1,280 维池化特征上训练独立的线性分类器。导出模型最后 19 项是带 walk/ 前缀的第二组概率。两组各自归一化，不能相加或按同一个概率分布解释。

补充训练来自 [Open Images](https://storage.googleapis.com/openimages/web/download_v7.html)。抽取 57 个原始标签，合并为楼梯、椅凳、猫、狗、手机或平板、电脑或屏幕、置物架、窗或百叶窗、垃圾桶、推车、轮椅、梯子、箱子、树木、门、盆栽或花瓶、箱包、桌子及其他。部分得分仅用于复核或排除误报。未重新训练目标定位模型。模型修改及许可见 [MODEL-NOTICES](../../app/src/main/assets/MODEL-NOTICES.txt)。不附带原图，外部图片及标注按来源的许可使用。

训练、验证、独立测试分别来自官方三个分区，按图像 ID 去重。同一张图只取一个框。训练图 2,748 张，每张用三种裁剪或翻转得到 8,244 个训练视图。验证图和测试图只使用一次外扩 12% 的标注框。验证集用于开发规则。独立测试在冻结规则后进行。原图经缩放和重新编码后，三个分区之间没有发现完全相同的文件。

## 本地回归数据

| 项目 | 结果 |
| --- | --- |
| 19 组验证集首选类别匹配 | 461 / 561 |
| 19 组独立测试首选类别匹配 | 320 / 410 |
| 50 张楼梯裁剪图上的候选检出 | 原几何规则 19 张，增加分类与斜边复核后 29 张 |
| 360 张其他标签裁剪图上出现楼梯候选 | 原几何规则 31 张，新规则 4 张 |
| 其中手机或平板、电脑或屏幕、窗或百叶窗、置物架共 80 张 | 原几何规则 17 张，新规则 1 张 |

这里比较的是图像裁剪后的几何候选及其语义复核，没有运行目标框遮挡逻辑、相机或时序提醒。混合画面可能同时包含楼梯和标注物。不能由这些数据推断真实行走检出率、距离或安全性。50 张中仍有 21 张未被新规则识别为楼梯。小样本、开源图片的拍摄分布和低分辨率都可能引入偏差。

## 复现

在此目录用 Python 3.12 运行。使用 ai-edge-litert 2.5.0、flatbuffers 26.12.11、numpy 2.3.5、Pillow 13.0.0 及 absl-py。仅训练需要下载公共数据。脚本会在当前工具目录保存图片、特征和模型，请预留磁盘空间。首次训练用空的 samples 和 vectors 目录，换模型或数据时使用新的工作目录。

1. 从 [Google 原始 EfficientNet-Lite0](https://storage.googleapis.com/mediapipe-models/image_classifier/efficientnet_lite0/int8/1/efficientnet_lite0.tflite) 取得 original.tflite，SHA-256 为 bc2ffe19c1118de0c0c2a9088992da5589722656e0fba81421385300a4a34b16。也可用本仓库 v0.4.1 的相同基础模型。
2. 下载 [标签](https://storage.googleapis.com/openimages/v5/class-descriptions-boxable.csv) 为 classes50.csv，[验证标注](https://storage.googleapis.com/openimages/v5/validation-annotations-bbox.csv) 为 val.csv，[测试标注](https://storage.googleapis.com/openimages/v5/test-annotations-bbox.csv) 为 test.csv。[训练标注](https://storage.googleapis.com/openimages/v6/oidv6-train-annotations-bbox.csv) 只取文件开头 128000001 字节，存为 t0.csv。选样固定随机种子，公开图源后续变化可能影响复现。
3. 依次执行以下命令。确保 collect.py 成功取得 3,309 张图，训练日志出现 2,748 张训练图和 561 张验证图。holdout.py 取得 410 张独立测试图。导出脚本核对原有得分和新增分类计算。blind.py 默认评估应用版本内置模型，复测新导出模型时可将其 model 变量指向 rebuilt.tflite。

~~~sh
python collect.py
python features.py original.tflite
python fit.py
python export.py original.tflite rebuilt.tflite
python holdout.py
python blind.py
~~~

4. 从仓库根目录构建 :app:compileDebugKotlin 后，在此目录用 JDK 17 编译并运行 Blind.java。类路径应包含当前目录、app/build/tmp/kotlin-classes/debug 和 kotlin-stdlib 2.0.21。输出各列为标签组、图像 ID、原几何候选、实时分支候选、照片分支候选、中心与全图的楼梯得分及两组取样中最高分标签。脚本均不进入 APK。

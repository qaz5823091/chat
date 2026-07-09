# Ripples — 離線 AI 語音 (TTS) 模型評測 App

100% 離線的 Android 原生 App,用來評測本地 TTS 模型。驅動:**Kokoro-82M ONNX** 與
**sherpa-onnx**(VITS / ZipVoice——台灣腔、零樣本聲音克隆)。
App id：`cc.cppdesigns.ripples`。

## 架構(Clean Architecture + 策略模式)

三個核心抽象讓「文字處理 / 模型推理 / 音訊播放」完全解耦,未來可橫向替換 ONNX、GGUF、TFLite、CoreML:

| 抽象介面 (`domain/engine`) | 實作 (`data/…`) |
|---|---|
| `Phonemizer` | `ChinesePhonemizer`(僅 Kokoro 路徑;sherpa 引擎自帶前端) |
| `AudioInferenceEngine` | `KokoroOnnxEngine`、`SherpaOnnxEngine`(由 `EngineDispatcher` 依 bundle 的 `engine` 欄位路由) |
| `AudioPlayer` | `PcmAudioPlayer` |

```
app/src/main/java/cc/cppdesigns/ripples/
├── di/                 手動 DI 容器 (AppContainer)
├── domain/             純 Kotlin:介面 / model / usecase / repository 介面
├── data/               實作:phonemizer / engine(+TextSplitter) / audio / model / voice
└── presentation/       MainViewModel + Compose UI(screen / components / theme)
```

## 建置 / 安裝

```bash
./gradlew :app:assembleDebug          # 產出 app/build/outputs/apk/debug/app-debug.apk (~53MB)
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

- compileSdk/targetSdk 36、minSdk 26、AGP 8.13.2、Kotlin 2.0.21、JDK 17。
- APK 已用 `abiFilters = [arm64-v8a, x86_64]` 瘦身(ONNX Runtime 原生庫)。

## 模型 bundle 格式

App **不內建模型**(300–500MB)。使用者用「匯入模型」透過 SAF 選一個資料夾,內容:

```
<你的模型資料夾>/
├── model.onnx          Kokoro ONNX 模型
├── config.json         見 app/src/main/assets/kokoro_config.sample.json
└── voices/
    ├── bella.bin        float32 little-endian 聲音特徵向量([256] 或 [rows,256])
    └── sarah.bin
```

匯入方式二選一(對應 spec):
- **複製到 App 資料夾**：存入 `filesDir/models/<id>`,載入最快,可勾「複製後刪除原始檔」。
- **直接引用來源路徑**：暫存於 `cacheDir`,不長期佔用 App 空間。

匯入時整個資料夾會遞迴複製;唯一必要檔是 `config.json`,其 `engine` 欄位決定 bundle 形態(未宣告 = `kokoro`)。

## sherpa-onnx bundle(台灣腔 / 聲音克隆)

依賴 `app/libs/sherpa-onnx-static-link-onnxruntime-*.aar`(來自 [sherpa-onnx releases](https://github.com/k2-fsa/sherpa-onnx/releases),
static-link 版不會與 onnxruntime-android 的 `libonnxruntime.so` 衝突,APK 約 +20MB)。
sherpa 引擎自帶文字前端(lexicon/jieba/espeak),走 raw-text 路徑、不經 app 的 `Phonemizer`
(見 `AudioInferenceEngine.acceptsRawText`)。

**`engine: "sherpa-vits"` — 台灣腔**([MediaTek Breeze2-VITS-onnx](https://huggingface.co/MediaTek-Research/Breeze2-VITS-onnx),121MB,原生台灣腔):

```
<資料夾>/
├── config.json          見 assets/sherpa_vits_breeze2_config.sample.json
├── breeze2-vits.onnx
├── lexicon.txt
└── tokens.txt
```

**`engine: "sherpa-zipvoice"` — 零樣本聲音克隆**(zh+en;[tts-models release](https://github.com/k2-fsa/sherpa-onnx/releases/tag/tts-models)
的 `sherpa-onnx-zipvoice-distill-int8-zh-en-emilia.tar.bz2`,手機 CPU RTF≈1):

```
<資料夾>/
├── config.json          見 assets/sherpa_zipvoice_config.sample.json(欄位對應解壓出的檔名)
├── <tokens / encoder / decoder / vocoder 模型檔>
└── voices/
    ├── mia.wav          5-10 秒、單聲道參考錄音(帶情感的台灣腔 → 輸出跟著像)
    └── mia.txt          該段錄音的逐字稿
```

## 卡拉OK字幕(Spotify 式)

`TextSplitter` 以標點切句(每段 <50 字,防 OOM)→ 逐句 `Dispatchers.Default` 合成並快取 →
`PcmAudioPlayer.playAndAwait` 邊播邊回報 `positionFrames`,ViewModel 據此推進高亮行與行內進度條。
**點任一句** → 中斷當前語音、從該句重新接續播放(`onSubtitleTapped` → `playFrom`)。

## 隱私 / 離線保證

Manifest **不宣告任何權限**(無 INTERNET、無儲存權限;匯入走 SAF scoped access)。
裝置上 `dumpsys package` 實測 declared/requested/install/runtime permissions 皆為空。
程式碼中無任何 Http/WebSocket、雲端 API、Analytics SDK。

## ⚠️ 上線前要補的關鍵缺口

1. **中文音素化(僅 Kokoro 引擎路徑;sherpa 引擎自帶前端不受影響)**：`KokoroPhonemizer` 目前是占位實作(內含少量示範拼音 + Latin 直通)。
   spec 範例「你好 → n i h a o」是去聲調的拼音字母,並非 Kokoro 真正的音素 token。生產需完整
   Han→pinyin 字典 + G2P(參考 `misaki`:jieba + pypinyin,或 eSpeak-NG IPA),二選一皆可離線:
   打包字典為 asset,或用 JNI 帶輕量 C++ G2P 庫。
2. **模型資產**：需自備 Kokoro `model.onnx` + `config.json`(填入完整 vocab)+ `voices/*.bin`。
3. **字幕時間軸**：Kokoro 不吐逐字時間戳,目前以「句」為粒度、依 PCM 長度推算,點擊跳轉也是句粒度。

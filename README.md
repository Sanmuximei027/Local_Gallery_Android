<div align="center">

# PicHub

**给画画的人用的 Android 本地相册**

从旧收藏里翻出一张参考图，给它打上标签，再拆开看它的光影和结构。

[**下载 v1.4.0 预览版**](https://github.com/Sanmuximei027/Local_Gallery_Android/releases/tag/v1.4.0)　·　[安装与升级](#安装与升级)　·　[反馈问题](https://github.com/Sanmuximei027/Local_Gallery_Android/issues)

</div>

| 随机翻看旧收藏 | 按 Tag 找灵感 | 用方体看透视 |
| :---: | :---: | :---: |
| [![首页的每日推荐、心动模式与随机照片](docs/screens/home.png)](docs/screens/home.png) | [![标签气泡和每个标签的图片数](docs/screens/tags.png)](docs/screens/tags.png) | [![在人物参考图上叠加可调节的方体](docs/screens/box.png)](docs/screens/box.png) |

<sub>点击截图查看大图。界面来自 PicHub，图库中的插画为 AI 生成的演示素材。</sub>

## 存过的图，怎么再找到？

想画一条傍晚的街道，只记得以前存过一张电车穿过晚霞的插画，忘了文件名，也忘了放在哪个文件夹。

- **先缩小范围。** 在侧栏的「设置 → 浏览来源相册」里选出存放参考图的目录。每日推荐、随机照片和心动模式可以各用一套来源。
- **随手翻一翻。** 首页每批载入 30 张，往下浏览会继续加载。想换一组就点「随机照片」。点缩略图右上角，等红心出现后再点一下，就能把它收进「相册 → 红心」。
- **给下次留个线索。** 打开照片，在未放大时向上滑，点 ＋ 添加「逆光」和「电车」。下次点 Tag 页的「逆光」气泡，就能把不同文件夹里的逆光参考放在一起看。

| 从侧栏回到常用标签 | 上滑给照片加标签 | 展开看图操作 |
| :---: | :---: | :---: |
| ![侧栏中的浏览日历和我的 Tag](docs/screens/drawer.png) | ![全屏看图时上滑出现的标签面板](docs/screens/add-tag.png) | ![操作菜单里的色阶和红心按钮](docs/screens/actions.png) |

## 拿一张参考图练习

**先看明暗。** 全屏看图时展开底部操作菜单，选「色阶 → 二分」。拖动阈值，看电车的轮廓什么时候和天空分开。再把阶数调到 3，看看站台落在亮部还是中间调。

**再看结构。** 点画笔图标进入「图片分析」，沿铁轨画两条参考线。用「添加方体」在车厢上拖出一个框，再用轨迹球调整角度，拖动厚度控件对齐车身。工具栏挡住画面时，可以拖动把手挪开它。

笔迹和方体单独保存在应用内，原图保持不变。打开「更多 → 观察分析」可以收起工具仔细看。

<details>
<summary>看图手势和更多界面</summary>

| 想做什么 | 怎么操作 |
| --- | --- |
| 沉浸看图 | 轻点照片切换控件，左右滑动翻页 |
| 检查细节 | 双击或双指缩放，放大后单指拖动，缩回原比例再翻页 |
| 按文件找图 | 搜索文件名或路径，或在「相册」切换照片、GIF 和视频 |
| 回到首页顶部 | 点首页上方的 PicHub 标题 |

| 相册分类 | 全屏看图 | 图片分析 |
| :---: | :---: | :---: |
| ![相册、照片、GIF、视频与红心分类](docs/screens/albums.png) | ![全屏照片与模糊背景](docs/screens/viewer.png) | ![可移动的分析工具栏](docs/screens/analysis.png) |

</details>

### 心动模式能找到什么？

先给喜欢的图片点红心，再进入首页的「心动模式」手动开始比较。PicHub 在设备上选取最多 5 张红心作为参考，从最多 300 张未收藏照片里找出画面相近的候选，最多展示 30 张。返回即可停止。

这是一次抽样。换一批可能看到不同结果，构图或颜色相近也不一定代表画风相同。

### 为什么有些照片已经有 Tag？

PicHub 会从特定格式的文件名里提取已有词条。例如 `Danbooru - 123 sunset railway.jpg` 会得到 `sunset` 和 `railway`。普通文件名可以手动补标签，无需重命名。预览版不包含 Debug 构建里的 WD Tagger 和 DINOv2 对比实验。

## 安装与升级

**Android 8.0（API 26）及以上**　·　[预览版 v1.4.0](https://github.com/Sanmuximei027/Local_Gallery_Android/releases/tag/v1.4.0)　·　[全部版本](https://github.com/Sanmuximei027/Local_Gallery_Android/releases)

在发布页的 **Assets** 里选择 `PicHub-v1.4.0.apk`。首次启动时，允许 PicHub 读取想看的照片和视频。只授权部分媒体时，图库只显示获准读取的内容。

> [!WARNING]
> 预览包使用调试签名，可能无法覆盖旧版、本地构建或其他批次的 APK。遇到签名冲突时，请保留原应用，优先在另一台设备上体验。卸载或清除应用数据可能丢失红心、手动标签、笔迹、方体和设置。仅备份原图无法保留这些记录。

<details>
<summary>开发者 · 构建、测试与源码入口</summary>

使用 JDK 21 和 Android SDK Platform 36.1，在项目根目录执行以下命令。

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleRelease
```

macOS / Linux 可执行 `bash gradlew :app:testDebugUnitTest :app:assembleRelease`。APK 位于 `app/build/outputs/apk/release/app-release.apk`。

界面使用 Kotlin 和 Jetpack Compose。可以从 [首页与标签](app/src/main/java/com/example/localgallery/PicHubScreen.kt)、[全屏浏览](app/src/main/java/com/example/localgallery/Pager.kt)、[色阶](app/src/main/java/com/example/localgallery/PhotoLevels.kt) 和 [相似图片推荐](app/src/main/java/com/example/localgallery/HeartTrialEngine.kt) 开始读代码。

</details>

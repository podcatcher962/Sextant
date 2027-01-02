# Sextant

**简体中文** ｜ [English](README.md)

安卓本地文件管理。纯原生 Java，界面不依赖任何第三方库，APK 约 860 KB
（体积主要来自四个协议与解压库：jsch、jcifs-ng、junrar、slf4j-api）。

界面中英双语，首页顶栏右侧那个 `EN` / `中` 胶囊点一下就能换，选择会记住；
第一次打开跟系统语言走。深浅色三档（跟随系统 / 浅色 / 深色），选了同样记得住。

> 名字取「六分仪」：航海时拿在手里、对着目标量出自己在哪的仪器。
> 文件管理器干的也是这件事——先知道自己站在哪一层，再决定往哪走。
> 中文名暂时空着，先用英文。

## 现在能做什么

- 浏览内部存储和存储卡（SD 卡），文件夹优先，可按名称 / 大小 / 时间 / 类型排序，正序倒序；文件夹行上标着里面有多少项（`文件夹 · 8 项`）。插了卡时，内部存储根最上面有一行「SD 卡」，点进去就是卡里的文件；在 SD 卡根上同一行换成「内部存储」，点一下切回来；标题、面包屑、标签都按卷来（`SD 卡 4013-9F87 › 书籍`）
- **历史记录**：打开过的文件夹记一份，最近的在最前（最多 40 条），`⋮ → 历史记录`
  里点一条就跳回去；弹窗右下角「清除历史」一次清空
- **排序按文件夹各记各的**：在哪个文件夹里改过，就只有那个文件夹用这套；
  没改过的沿用你上次用的那套。存在本地，退出应用、重开手机都还在
- **多标签页**：顶栏下面那一排，`+` 新开一页，点标签切页，`×` 关掉。
  搬运文件时左边一页留在源目录、右边一页去目标目录，不用来回按返回。开的页记在本地
- **存储分析**：哪个文件夹最占地方（前 12 名带比例条，点进去可以继续往下钻）、
  最大的文件 Top 20、以及「重复文件」扫描 —— 同大小、同带头、同 SHA-256 才算重复，
  一组可以留第一份把其余移进回收站。文件夹和最大文件每一行右边有 `⋮`（长按整行也行）：
  文件夹能「在文件管理器中打开 / 删除整个文件夹」，文件能「打开 / 打开所在文件夹 / 删除」，
  删除先进回收站、7 天内可还原，删完自动重扫；回收站目录本身不计入统计和查重
- **校验和**：选中文件算 SHA-256，长按复制走。跟 `sha256sum` 对过，一字节不差
- **内置查看器**：点图片就地看，双指缩放、双击放大、左右滑翻同目录的下一张；
  文本文件按等宽字体显示，自动识别 UTF-8 / GBK，可选中、可复制全文
- **文本能直接改**：查看器底部「编辑」进去改，改完「保存」。写回时用的是读进来那套编码
  （UTF-8 还是 GBK、有没有 BOM 都记着），中文不会变乱码；超过 2 MB 的只给看，不给改
- **复制 / 移动 / 粘贴**：选中后复制或剪下，进到目标目录从底下的提示条粘贴；
  同名问一句「都留 / 覆盖 / 跳过」，整批带进度、可随时取消
- **回收站**：删除先进回收站，7 天内可还原，也能彻底删或一键清空
- **收藏夹**：长按选中后 `⋮ → 收藏到收藏夹`，文件和文件夹都能收；已收藏的列表第二行开头带 ★，
  `⋮ → 收藏夹` 里一点就跳过去（文件则照常打开）
- **返回上层记得位置**：从子目录退回来会停在刚离开的那一项附近，切标签、退搜索也一样，
  不会一下跳回列表开头
- **到顶层不显示返回箭头**：在内部存储根或 SD 卡根上，左上不再有那个能点退出的箭头，
  退出交给系统返回键，免得误触
- **批量重命名**：规则里用 `{name}` `{n}` `{ext}`，输入时实时预览前三条结果
- **压缩成 ZIP**：多选后打包，带进度
- **缩略图**：图片和视频都在列表里直接给画面，视频取第 1 秒那一帧（第 0 帧常常是黑场）；
  缩过的图落一份到本地缓存，退出再进来同一个文件夹不用重解一遍，滚得快也不卡
- **用其他应用打开**：列出所有能处理这个文件的应用并带图标；自己写的程序里声明过
  能接这类文件的（言札就是）带一个小点、排在前面
- **发送到电脑**：多选文件后 `⋮` 菜单第一条就是「发送到电脑（3 个）」，交给 LanSplice
  按局域网直传，配过对的电脑直接开始传；单文件也有这一条
- **送给自家程序**：选中单个音频 → `⋮` 菜单最上面直接给出「用夜车厢打开」「用言札打开」。
  夜车厢那条会直接起播，且不写进它的曲库；入口只在对方装着、且版本够新时才出现
- **面包屑路径可点**：标题下面那行，每一节都能点，点哪节跳哪层，不用一级级按返回
- **搜索**：在当前文件夹里连子文件夹一起找文件名，边打边出结果，结果第二行标出它藏在哪个子目录；
  搜索框右边那个「当前 / 全部存储」胶囊一点，范围就换成整个存储（当前所在的卷：内部存储或整张 SD 卡）
- **分类浏览**：`⋮ → 分类浏览` 按图片 / 视频 / 音频 / 文档 / 下载五类列出整机的东西，新的在前。
  走的是系统媒体库，不遍历目录，几万张照片也是秒出；列出来的仍是真实文件，
  点开、长按多选、删除压缩跟平常一模一样
- **属性**：名称、类型、位置、大小、修改时间、读写权限；文件夹的大小递归统计
- 打开文件（交给系统里能处理它的应用）、分享（单个或批量）
- 重命名（只选中主名，扩展名留着）、删除、新建文件夹
- 长按进多选，批量复制 / 移动 / 改名 / 分享 / 删除
- **中英双语**：所有界面文字、菜单、对话框、错误提示、使用说明、关于、免责全部两套，
  首页顶栏一键切换，不用去系统设置改语言
- **深色主题**：跟随系统 / 浅色 / 深色三档，选了记得住；图标和分类色块跟着换，不是简单反色
- 隐藏文件默认不显示，菜单里可以打开
- 图标全部现画：文件夹是夹子，文件按扩展名给底色（文档红、图片绿、音频橙、视频紫、压缩包棕）
- **使用说明、免责与许可、关于**：应用内独立页面，不是一行 toast
- **关于页带检查更新**：按下时才向 `api.github.com` 发一次 GET，8 秒超时，
  带 `User-Agent: Sextant/<版本>`；版本不同就说去官方页面拿，一样就说已是最新
- **关于页还有「兰兰软件集」**：一个按钮打开作者的软件集合页，看看还写过什么。
  地址写死在程序里，`openUrl` 里只放行 `github.com/podcatcher962/` 与
  `podcatcher962.github.io/` 两个域，被改过的包没法把这个按钮指向别处
- **网络存储**：SMB / WebDAV / FTP / SFTP 四种，列表、下载、上传、新建文件夹、
  改名、删除都能用，和本地一套操作手感。账号密码只存本机
- **压缩包**：点 `.zip`、`.rar`、`.tar`、`.tar.gz`（`.tgz`）直接看里面有什么，不用先解压；
  只列当前这一层（子文件夹在前），点文件夹进去、返回键回上一层，文件夹行上标着里面有多少项；
  ZIP 里的中文名按 UTF-8 / GBK 自动认（同一个包两种编码混着也能认），不再乱码；
  能解压到同名文件夹，带 `../` 的条目会被挡掉。tar 与 tar.gz 是自己解的，没为它多装一个库，
  GNU 长文件名和 pax 扩展名都认，所以中文名、深层目录不会乱码
- **带密码的压缩包**：碰到加密的 ZIP / RAR 会问一次密码，密码只留在本机内存里。
  ZIP 走的是 PKWARE 传统加密（ZipCrypto），按中央目录自己解，不依赖系统库
- **用浏览器看手机**：`⋮ → 用浏览器看手机`。手机和电脑连同一个 Wi-Fi，电脑扫屏幕上的码，
  就能在浏览器里看当前这个文件夹、点开文件、下载。只读，不能上传、改名、删除；只开这一个
  文件夹；5 分钟没人访问、或开满 30 分钟，自己关；口令每次重新生成，关掉立即作废。
  全程不连互联网，只有这个 Wi-Fi 里的设备能访问。手机切到别的应用也不断（有前台服务撑着）

## 版本记录

### 1.8.3（2027-01-02）

**插了存储卡（SD 卡）现在能看到了：内部存储根最上面多出一行「SD 卡」，点进去就是卡里的文件；在卡根同一行换成「内部存储」，点一下切回来。**

小红书上有用户问「如何查看 SD 存储卡」。拿插了卡的平板实测：软件本来就读得了卡里的文件（用调试入口把路径指过去，19 个文件夹连中文名和项数都对），但界面里没有入口——只认内部存储一个根，卡插着也进不去。

- **卷入口行**：在存储卷的根上（内部存储根 / SD 卡根），列表最上面列出手里别的卷：「SD 卡 / 4013-9F87 · 点这里看存储卡里的文件」；在 SD 卡根则是「内部存储 · 点这里回到内部存储」。进到子目录、搜索、多选、分类里不显示
- **标题、面包屑、标签按卷走**：SD 卡里标题「SD 卡 4013-9F87」，路径从卷根开始（`SD 卡 4013-9F87 › 书籍`），不再从 `/ › storage › 4013-9F87` 铺起；标签页上是短的「SD 卡」
- **搜索范围按卷算**：「全部存储」在 SD 卡里就搜整张卡、在内部存储里搜内部存储，提示文字改成「整个存储」
- **返回跟内部存储一样**：SD 卡根不显示左上返回箭头，系统返回键退出应用；子目录照常回上级
- **顺带修 Android 8.x 首次启动的权限横幅**：原来写着「所有文件访问权限」（那是 Android 11+ 的说法），8.x 上改成「存储权限」，与弹出来的授权框一致
- 卡是用 `getExternalFilesDirs` 认出来的（截掉 /Android/… 就是卷根），没用只有 API 30 才有的 `StorageVolume.getDirectory()`；没插卡或读不了时入口行不出现

**本版实测**（小米平板4，Android 8.1 / MIUI 10，插卡卷 4013-9F87）：安装包 881,505 B（860.8 KB）、versionCode 18300。全新安装后内部存储根顶部出现「SD 卡」行；点它进卡根（19 项；标题/面包屑/标签正确）；点「书籍」进 77 项子目录（`SD 卡 4013-9F87 › 书籍 · 77 项`）；返回键回卡根、再按退出应用；卡根点「内部存储」行切回内部存储；深色与英文界面实拍核对（`SD card 4013-9F87 › 书籍`）。

**已知**：`⋮ → 分类浏览` 走系统媒体库，Android 8.1 上媒体库只覆盖内部存储的图片/视频/音频，在 SD 卡里点分类看到的仍是内部存储那一份；看卡里的内容请按文件夹进。

### 1.8.2（2026-12-31）

**视频缩略图不再是一块黑：片头黑场的片子会挑片名卡，挑不到就给一张看得清的画面。**

小红书上有用户反馈：视频列表里有的有缩略图，有的只有一块黑。查下来不是解不出来——
以前固定取第 1 秒、按最近关键帧取，而电影、剧集片头常有几秒到几十秒黑场，取到的
就是黑场里的帧，看着像没有封面。

- **先找片名卡**：在片头（最多前 3 分钟）按时间点取帧，外圈是单色、过 0.8 秒画面几乎没变的
  就认作片名卡/字幕卡；关键帧没踩中再按精确帧试几个点
- **挑不到就保底**：取片头第一张不是黑场的画面（跳过黑场、白场和淡入中的暗帧）；整段都黑才退回第 1 秒
- **解不出来再问系统**：自己取帧失败（少数 HDR / 冷门编码）时，用系统媒体库的缩略图兜底
- **快一点**：解码线程 2 → 3 个，后进先出（正看着的那几行先出图）；解不出来的文件 30 秒内不重试，免得一张坏文件反复占着线程
- **缓存换新目录**：旧缩略图缓存里混着黑封面，升级后自动重取（旧缓存目录顺手清掉）
- **检查更新改去国内好打开的页面**：「去下载」先打开软件集里这一页的快速下载（走加速入口），GitHub 官方发布页放在旁边作备选

**本版实测**（真机 22122RK93C，Android 14）：安装包 877,409 B（856.8 KB）、versionCode 18200。
合成测试片：片头黑 4 秒后接片名卡 → 缩略图取到片名卡；25 秒处才出片名卡 → 也取到片名卡；
全程正片 → 正常画面；纯黑 10 分钟 → 黑帧兜底；H.264 / HEVC / 10bit / 4K / 带旋转的都能出图；
损坏文件与 0 字节文件 30 秒内不重试；关于页「检查更新」弹窗实拍核对（快速下载 / GitHub 官方页 / 稍后）。

### 1.8.1（2026-12-30）

**文件夹行上显示有多少项；压缩包里的中文名不再乱码，也不再一打开就是一整串路径。**

小红书上有用户指出两件事（还有一个是读法上的问题）：

- **文件夹显示项数**：文件列表里每个文件夹行多了「文件夹 · N 项」，只数这一层的直接子项，
  空文件夹写「0 项」。和系统文件管理器里「4 项」「2 项」那种写法一致
- **压缩包里的中文名乱码**：ZIP 的中文文件名大多是 GBK 字节，却没打 UTF-8 标志位，
  而上一版一律按 UTF-8 硬解——列表里是一串问号，解压出来也是乱码名字。
  同一个包里还常常两种编码混用（带表情的目录名是 UTF-8，别的目录是 GBK）。现在逐条判断：
  Unicode Path 扩展字段（7-Zip 等会写）→ 严格 UTF-8（纯英文名在这步就过了）→ 不合法再按 GBK 解；
  列出来的名字和解压出来的文件名用的是同一套解码
- **压缩包不再平铺**：以前把一个包里的所有条目连完整路径一起铺成一长串「夜巡者EP6加长版/夜巡者EP6/…」，
  层级一深就是「一堆文件」。现在只列当前这一层：子文件夹在前、文件在后，点文件夹进下一层，
  左上角箭头或系统返回键回上一层；标题下面写着当前在包里哪一层（`夜巡者EP6加长版 › 夜巡者EP6`），
  底部写着这一层的「N 项 · M 个文件 · 大小」。没有显式目录项的包也能按路径里的 `/` 自动分好层级

**本版实测**（真机 22122RK93C，Android 14）：安装包 877,409 B（856.8 KB）、versionCode 18100。
拿合成测试包实测（16 个条目，GBK 与 UTF-8 混用、带 emoji 目录名、四层嵌套，另有一个纯 GBK
无目录项的包）：列表与解压文件名全部正确；`--ez selftest true`：`zip listed=16 out=9 files=9
bytes=1271861 ALL PASS`；文件夹行「文件夹 · N 项」与压缩包逐层浏览、路径、计数栏实拍核对。

### 1.8.0（2026-12-19）

**存储分析里每一行都能直接动手了。**

之前只能看：文件夹点了是继续往下钻，最大的文件点了直接打开——想删掉那个占地方的大文件夹，
还得自己回文件管理器一层层找。现在「最占地方的文件夹」和「最大的文件」每一行右边多了个 `⋮`，
长按整行也一样，弹出这一项能做的事：

- 文件夹：在文件管理器中打开 / 删除整个文件夹（进回收站）
- 文件：打开 / 打开所在文件夹 / 删除（进回收站）

点中间还是原来的动作，两个不冲突。删除前先问一句，写清楚会移进回收站、7 天内都能还原；
删完自动重扫，总大小和占比条跟着变。「重复文件」那一组本来就有「留第一份，其余进回收站」
和「打开第一份所在的文件夹」。

顺手把回收站目录 `.sextant_trash` 从统计和查重里排除了——它本来有单独的页面，之前会被算进
总大小，体积大的时候还会出现在「最占地方的文件夹」里，点进去只看到一串编号目录。

**本版实测**（真机 22122RK93C，Android 14）：安装包 873,313 B、versionCode 18000。
自测 `--ez atest true`：回收站目录不计入、最大的文件与文件夹排对、文件与整个文件夹移进回收站后
都能原样还原、删完重扫数字不变，全部通过。

### 1.7.0（2026-12-10）

**用浏览器看手机：电脑上什么都不用装，也能拿手机里的文件。**

`⋮ → 用浏览器看手机`。手机和电脑连同一个 Wi-Fi，电脑浏览器扫一下屏幕上的二维码，
那边就打开当前这个文件夹，点开文件、逐个下载。

二维码是自己写的（`Qr.java`）：字节模式、纠错等级 M、版本 1~10，按 ISO/IEC 18004
走数据编码 → 分块 RS 纠错 → 交织 → 八种掩码挑罚分最低的那个。没有引第三方库——
为一个二维码多带几百 KB 不划算，也不想哪天依赖没人维护就编不过。生成结果拿 zxing-cpp
逐个版本解码核对过，21×21 到 33×33 六组全部还原一致。

安全上按「最坏情况是被看」来设计，规矩都写在代码里、不靠界面提醒：
只认 GET / HEAD，PUT / POST / DELETE 一律 405；只共享一个目录，存储根与 Android/ 拒开；
请求路径规范化成真实路径后再和根比一遍，`../` 和符号链接都跑不出去；地址里带一次性口令，
每次开启重新生成、关掉即作废；空闲 5 分钟、总时长 30 分钟、换 Wi-Fi、口令连错 8 次，
四种情况自己关；只绑 Wi-Fi 那个私有网段地址，移动数据接口根本不监听。

切到别的应用也不断——共享期间有一条常驻通知，上面直接带「停止」，系统不会轻易回收进程。

**顺手修了那 863 行里一个没被测到的错。** `WebServer.rootProblem()` 原本把
「父目录是 `/storage/emulated/0`」也判成「要共享的是存储根」，于是 Download、DCIM
这类正常文件夹全被拒，界面上只剩一句「存储的根目录不能共享」。父目录等于存储根，
恰恰说明自己在根下面一层，是该放行的——这条不改，整个功能等于用不了。

**本版实测**（真机 22122RK93C / Android 14，同一 Wi-Fi 下从电脑访问）：
安装包 869,217 B、versionCode 17000。取首页 200、9.9 KB、一次列出 76 项；
下载一个 9,993,652 B 的 mp4，落地字节数与原文件逐个对上；
无口令 403、错口令 403、`../../` 穿越 403、POST / PUT / DELETE 全部 405；
切到桌面 4 秒后再访问仍是 200，通知栏那条「正在共享 Download」也在。

### 1.6.2（2026-12-08）

**关于页「我的其他软件」：没装的也给一个入口。**

以前那四行，装了的右边有「打开」，没装的就只剩一个灰名字，用户看着不知道去哪里找。
现在没装的右边是「获取」，点一下用浏览器打开兰兰软件集首页，那里有每个软件的说明和下载。

不直接链安装包，有两个原因：安装包名带版本号，改一次就 404；而且直接把人丢到一个 APK
文件上，比先看到说明页更容易误装。名字也不再压暗——右边已经有按钮说明状态，左边调灰
反而像这行不能用。

**顺手把「发送到电脑」到底靠谁说清楚了。** 这条是 LanSplice 的活：Sextant 只把文件通过
Android 标准分享递过去，建连接、配对、传输都在 LanSplice 里，所以手机和电脑两边都要装、
同一路由器下配对过一次。不想装也行——电脑开一个共享文件夹，在「网络存储」里添 SMB 地址，
直接上传，这条是 Sextant 自己做的。这段话写进了「使用说明 → 还没装的」。

**本版实测**：安装包 861,025 B、versionCode 16002，自测 14 项仍 `ALL PASS`。
在四件都装齐的机器上用 `--ez missing true` 空跑一遍，四行全部显示「获取」；
同一个地址用系统 Intent 打到浏览器，实测能加载出软件集页面。

### 1.6.1（2026-12-08）

**修 1.6.0 的一个崩溃：点右上角 ⋮ 就退出。**

「分类浏览」那一行为了让它排在菜单最上面，序号写成了 `-1`。Android 的菜单内部
拿这个序号做分组判断，负数直接抛 `IllegalArgumentException`，菜单一行都还没画出来就崩了。
改成从 0 开始的正序，后面几条依次后移。

顺手给自测加了第 14 项：把「浏览态 / 选中态 / 排序 / 分类」四套弹出菜单真建一遍、
但不显示。这类菜单平常只在点开的那一下才构建，原来的 13 项自测一条都碰不到，
所以 1.6.0 才会把这个崩溃带到线上。现在 14 项在真机上一起跑，末行是 `ALL PASS`。

**另外，关于页「许可」那段重写了。** 原来写的是「不能把作者改成别人再声称原创」——
像在设防，是我写过头了。现在只说 MIT 要的两样：署名 + 许可全文，署名中文名与英文名并列：

```
MIT License
Copyright (c) 2026 永远的兰兰
(Lanlan Eternal)
```

落款同样写全：`© 永远的兰兰 · Lanlan Eternal`。

**本版实测**：安装包 856,929 B、versionCode 16001；自测 14 项，多出一行
`menu ok`，末行 `ALL PASS`。

### 1.6.0（2026-12-08）

**四件「本来该有、一直没有」的小事，外加补一个按钮。**

- **文本能直接改**：查看器原来只能看。现在底部有「编辑」，改完按「保存」，
  写回用的是读进来那套编码（UTF-8 / GBK、有没有 BOM 都记着）。手机上改 `.txt`、
  `.srt`、配置文件，不用再拷回电脑改一遍再拷回来。超过 2 MB 只给看不给改
- **分类浏览**：`⋮ → 分类浏览`，图片 / 视频 / 音频 / 文档 / 下载五类。
  不按路径找，按「它是什么」找。走系统媒体库，不遍历目录，几万张照片也是秒出
- **视频有缩略图了，而且会落盘**：原来只有图片有缩略图，视频一律给个扩展名色块；
  而且解出来的图只存在内存里，退出应用就没了。现在取第 1 秒那一帧（第 0 帧常常是黑场），
  另存一份 JPEG 到 `cacheDir/thumbs`，第二次进同一个文件夹直接命中，不用重解
- **tar / tar.gz**：自己解 512 字节头，没为它引库（`commons-compress` 光 jar 就 1 MB，
  比整个 APK 还大）。GNU 长文件名、pax 扩展名都认，中文名和深层目录不会乱码
- **关于页补「兰兰软件集」按钮**：1.5.0 发得比这条规矩早，这次补上

**本版实测**（红米 K80 至尊版 / Android 15 / HyperOS）：

| | |
|---|---|
| 安装包 | 856,929 字节（836.8 KB），versionCode 16000，minSdk 26 |
| 文本编辑（UTF-8） | 61 → 83 字节，追加那行读回在位，`enc=UTF-8 bom=false ALL PASS` |
| 文本编辑（GBK） | 39 → 55 字节，仍按 GBK 写回，读回中文正常，`enc=GBK ALL PASS` |
| 分类 · 下载 | 47 项，标题「下载 · 47 项」，按时间倒序 |
| 分类 · 文档 | 75 项，按 MIME 认，不遍历目录 |
| 视频缩略图 | 两个 3 秒 mp4 都出真实画面（色条 / 格子）；日志 `命中 xxx.jpg` 证明走的是磁盘缓存 |
| tar.gz | 6 项 / 解出 3 个文件 / 5382 字节，`tar listed=6 out=3 files=3 bytes=5382 ALL PASS` |
| 回归 | 原有 13 项自测 `ALL PASS` |

**这一版没做到的**：图片 / 视频 / 音频三类要 Android 13 起的媒体权限（`READ_MEDIA_*`），
这台机器上「所有文件访问」替代不了它。第一次点会弹一次系统框，给过就记住；
不给的话这三类是空的（会明确提示），文档和下载照样能用。

**联网口径**：本版一条网络请求都没加。分类读的是本机媒体库，缩略图写在本地缓存。

### 1.5.0（2026-12-08）

**和自家程序连起来。** 文件管理器本来就是个中转站——找到一个音频，真正的去处是
播放器或转写工具；一堆照片，真正的去处是另一台电脑。都不该先在一长串系统应用里挑一次。

- **多选之后「⋮」菜单第一条就是「发送到电脑」**：选中三个文件，条目写
  「发送到电脑（3 个）」，点一下交给 LanSplice，配过对的电脑直接开始传，
  不用再去相册里一个个分享。这是本版最主要的一条
- **长按单个文件也能送进夜车厢 / 言札**：音频 → 用夜车厢打开（起播，不进它的曲库）、
  用言札打开（送去转写）
- **只列真能用的**：对方没装、或者版本还没到认这个参数的，入口不出现。点了打不开
  比没有入口更糟，这条是硬规矩
- **递的是 `content://` URI 带一次性读授权，不是绝对路径**：夜车厢、LanSplice
  都不是整盘权限，给路径反而读不到
- **关于页新增「我的其他软件」**：LanSplice、夜车厢、墨吟、言札，装着的右边给「打开」，
  没装的只留名字——不写下载地址
- **外部能把 Sextant 当坐标用**：`--es show <文件路径>` 会打开它所在的目录并把那一项
  滚到眼前。别的程序要加「在文件管理器中显示」，一行跳转就行

**顺手修掉一个一直没被发现的问题。** 以前递给别的程序的 URI 长这样：
`content://cn.lanlan.sextant.files//storage/...`（双斜杠）。系统记授权时用的是双斜杠
那份，接收方打开时用的是被规范化成单斜杠那份，两边对不上，一律判 `Permission Denial`——
表现是「点了发送，对方一个文件也读不到」。改成单斜杠后一次通过。同时给 `FileBridge`
补了 `openAssetFile`（带真实字节数）与 `getType`，播放器才拿得到时长、进度条才拖得动。

**配合的改动**：夜车厢 1.10.1（`playfile` 接收入口）、LanSplice 手机端 1.10.5
（收到分享直接发、连不上时自动重搜局域网里的电脑）。三个一起用才有上述效果。

**本版实测**（Redmi K80 至尊版 / Android 15）

| 项 | 结果 |
|---|---|
| 多选发到电脑 | 选 3 个 mp3，「⋮」菜单显示「发送到电脑（3 个）」 |
| 端到端传输 | 选 2 个（24.0 MB / 22.0 MB）→ 电脑端收到 25,165,824 与 23,068,672 字节，与源文件逐字节一致 |
| 自动重搜 | 手机里存着旧地址 192.168.0.100、电脑实际是 .111：12 秒无响应后自动广播、改地址、连上并传完 |
| 夜车厢接收 | 3 秒测试音频，播放条显示 0:03 / 0:03，进度正常 |
| `--es show` 定位 | 打开 `有声书`，第一项「第 01 讲.mp3」被选中并滚到可见处 |
| 文件操作自测 | 13 项全过，末行 `ALL PASS` |

体积 836,449 B（816.8 KB）。

### 1.4.3（2026-12-08）

**每个文件夹自己记住排序。** 1.4.1 记的是「这一屏滚到哪儿」，排序从来没存过，
退出应用就回到默认的按名称正序——这是这次补上的真缺口。

- **排序落盘**：`SharedPreferences` 里按路径存一份 `模式|正序`，当前目录改完立刻写
- **按文件夹分开**：`Download` 设成按时间倒序，`我的文件` 仍是按名称正序，互不影响；
  没单独设过的目录沿用「上次用的那套」
- **使用说明的「浏览」节**补了一条，讲清这套规则
- **历史记录**：打开过的文件夹按最近顺序存本地（最多 40 条，去重、重访挪到最前），
  `⋮ → 历史记录` 列出来，点一条跳过去；同一弹窗右下角「清除历史」清空；
  文件夹已经不在了会提示并自动去掉
- **自测入口**：`--es sort 2 --ez asc false` 直接定排序并落盘，
  `--ez sortdbg true` 把读到的值打进 `SextantSort` 日志；
  `--ez hist true` 直接弹历史，`--ez histclear true` 先清空

**本版实测**（Redmi K80 至尊版 / Android 15）

| 步骤 | 日志 |
|---|---|
| Download 设成按时间、倒序 → force-stop → 重开 | `dir=…/Download mode=2 asc=false src=dir` |
| 我的文件（没设过）| `dir=…/我的文件 mode=2 asc=false src=default`（沿用上次那套）|
| 我的文件改成按名称、正序 → 再看 Download | Download 仍 `mode=2 asc=false src=dir`，两目录各记各的 |
| 历史记录 | 连开 Download、我的文件 两次，弹窗按最近顺序列两条；清空后只剩当前目录一条 |

体积 828,257 B。**注意**：1.4.1 / 1.4.2 / 1.4.3 三版体积一模一样，不是「没改代码」——
dex 确实长大了（1,739,312 → 1,740,352），是 apksigner 的签名块会按 4 KB 对齐补白，
小改动被补白吃掉，总长看起来不变。

### 1.4.2（2026-12-08）

只动关于页和仓库，不改功能。

- **关于页「许可」四段，不再中英各排一遍**：MIT 版权行 → 欢迎 fork → 许可要求 → 落款。
  许可那段只说 MIT 要的两样：版权署名 + 许可全文
- **落款看得清了**：`© 永远的兰兰` 之前用最暗的那级灰，深色主题下几乎糊进背景；
  改成和正文同色。署名不该藏在角落
- **仓库里两处清理**：`tools/SmbProbe.java` 里写死的局域网地址改成占位示例；
  出宣传片的脚本（带本机绝对路径）不再进公开仓库，留在本地

**本版实测**（Redmi K80 至尊版 / Android 15）

- 关于页浅色 / 深色各一张：许可节只剩 MIT 版权行 + 一段话 + 落款，没有重复段
- 体积 828,257 B，与 1.4.1 相同（签名块按 4 KB 对齐补白，小改动看不出来）

### 1.4.1（2026-12-08）

按小红书上的三条反馈改的，另外补了一处许可文件的漏。

- **返回上层不再跳回开头**：每个目录记住停留的滚动位置；从子目录退回时优先把刚离开的那一项
  滚到可见处，再退而用记忆的位置。切标签页、退出搜索同样还原
- **到顶层去掉返回箭头**：内部存储根 / SD 卡根上左上只剩标题，不再有一个点了就退出的箭头；
  非顶层仍保留，用来回上一级。系统返回键在顶层退出应用，跟夜车厢一致
- **收藏补齐**：长按多选后 `⋮` 里有「收藏到收藏夹 / 从收藏夹移出」，文件和文件夹都支持；
  列表第二行开头显示 ★；收藏夹里点文件直接打开，点文件夹进去；原文件不在了会提示并自动清掉
- **APK 里补上 `assets/LICENSE`**：此前 README 写了但包里没有，现在解包就能看到
  `Copyright (c) 2026 Lanlan Eternal`

**本版实测**（Redmi K80 至尊版 / Android 15）

- 文件操作自测 **13 项 ALL PASS**（`--ez ztest true`）：原 12 项之外，
  新增 `fav add2 dup1 remove1 ok=true`、`top root=true child=true deep=true`
- 位置记忆：`--ez backpos true --ei at 6` → `kid=4 got=2 ok=true`（改之前是 0）
- 收藏星标：`--ez favadd true` → `favadd n=3 stored=3`，截图确认前三行第二行出现 ★
- 体积 828,257 B（809 KB），比 1.4.0 多 4.1 KB（新代码 + 1 KB 的 LICENSE）

### 1.4.0（2026-12-07）

按「别人有、我们没有」的清单补了一轮，都是日常真会用到的东西：

- **多标签页**：顶栏下面一条，`+` 开新页，点切页，`×` 关页，长按可以「只留这一页」；
  关闭的开着的页记进本地，下次打开还是那几页
- **存储分析**：递归统计，前三名数字是总大小 / 文件数 / 文件夹数，下面是占比条，
  点文件夹往下钻、返回键退一层；带「停止」
- **重复文件**：三道筛（大小 → 头 64 KB → 整份 SHA-256），按浪费空间排序；
  一组里可以「留第一份、其余进回收站」，进的是回收站不是直接删
- **校验和**：SHA-256，一次最多 8 个文件，结果可全选复制
- **内置查看器**：图片按屏幕降采样解码（4000×3000 不会 OOM）、读 EXIF 方向自动转正、
  双指缩放、双击放大、左右滑翻页；文本 UTF-8 严格解失败自动退 GBK，最长显示 2 MB
- **跨目录全局搜索**：搜索框右边的范围胶囊，从「当前」切到「全部存储」，最多列 900 条
- **带密码的 ZIP / RAR**：加密 ZIP 自己按中央目录解（Android 的 `java.util.zip.ZipFile`
  一见加密标志就整包拒绝：`invalid CEN header (encrypted entry)`），RAR 交给 junrar

**本版实测**（Redmi K80 至尊版 / Android 15）

- 文件操作自测 **12 项 ALL PASS**（`--ez ztest true`）：
  `copy files=3` / `冲突 dup=1 files=6` / `move moved=true` / `回收站 in=1 gone=true → restore=1 back=true` /
  `zip entries=5/5` / `expand=旅行_7.jpg` / `sha256 len=64 same=true diff=true` /
  `dups groups=1 files=2` / `analyze files=3 bytes=60001 sum=60001` / `tabs ok=true` / `清空 exists=false`
- 加密 ZIP（自己造的 ZipCrypto 包，300 KB 二进制 + 中文名）：`listed=2 out=2 files=2 bytes=300040`
- 加密 RAR（WinRAR `-p`）：`listed=2 out=2 bytes=300040`；无密码 RAR：`listed=1 out=1`
- 明文 ZIP 回归：`listed=2 out=2 bytes=300040`
- SHA-256 与设备自带 `sha256sum` 逐位一致
- 全盘存储分析：**284 GB / 63,935 个文件 / 105 个文件夹**，约 50 秒，无 OOM
- 重复文件（扫 Download）：**62 组 / 可腾出 271 MB**，最大一组是 70 MB 的 apk 两份
- 体积 824,161 B（804.8 KB），比 1.3.0 多 24.7 KB，没加任何新的第三方库

### 1.3.0（2026-12-07）

把「能看」补成「能干活的」。

- **复制 / 移动 / 粘贴**：多选底栏最左两个。复制或剪下之后，屏幕底下浮出一条
  提示（`已复制 3 项` + `粘贴到此处` + `×`），进任何目录都还在。
  同名不问不行：目标里已有同名的先问「两份都留 / 覆盖 / 跳过」。
  整批带进度条，随时可取消；同分区走 rename，瞬间完成不占第二份空间
- **回收站**：删除改为搬进 `/sdcard/.sextant_trash`，索引记原路径和删除时间。
  独立页面可逐项还原 / 彻底删 / 清空，过 7 天自动清。
  真要一次删干净走「更多 → 彻底删除」
- **收藏夹**：`⋮ → 收藏这个文件夹`，「⋮ → 收藏夹」里列出来，点一下跳过去
- **深色主题**：跟随系统 / 浅色 / 深色三档，选完记在本地。配色是单独一套
  （背景 `#121418`、文字 `#E6E9EE`），文件夹图标、类型色块、勾选圈都跟着换。
  弹窗按深浅套不同系统主题，不会出现「白底浅灰字」
- **批量重命名**：`{name}` 原名、`{n}` 序号、`{ext}` 扩展名，输入时实时预览前三条
- **压缩成 ZIP**：多选打包，默认名取当前目录名，带进度与取消
- **图片缩略图**：128px 降采样解码，两个线程的池子，最多缓存 120 张
- **用其他应用打开**：露出真实应用列表（图标 + 名字），自家那几个置顶并带 `·` 标记
- 新增 `<queries>` 声明，Android 11 起不声明的话应用列表只剩自己
- 顺手修：`forceDarkAllowed=false`，系统深色模式下不再把浅色界面反成一半

本版实测（真机 Redmi K80 至尊版，Android 15）：

| 项 | 结果 |
|---|---|
| 文件操作自测 | `copy ok=1 files=3` / `conflict dup=1 files=6` / `move ok=1 moved=true` / `trash in=1 gone=true` / `restore=1 back=true` / `zip entries=5` / `expand=旅行_7.jpg` / `clear exists=false`，**ALL PASS** |
| WebDAV | `list=3 mkdir=ok put=ok get=21B mv=ok verify=ok rm=ok` 全过 |
| FTP | `list=4 mkdir=ok put=ok get=21B mv=ok verify=ok rm=ok` 全过 |
| 界面 | 浅色 / 深色各截：首页、多选、回收站、网络存储、关于、帮助、打开方式、粘贴条，无错位与残留 |
| 弹窗 | 深色下为深底浅字，浅色下为白底黑字；同名、批量改名、压缩、主题四个对话框逐一看过 |
| 体积 | 746,337 B（728.8 KB），比 1.2.0 多 24.0 KB |

体积涨的这 24 KB 全是新代码：Ops（复制移动压缩）、Trash、Fav、TrashActivity、
EntryAdapter 的缩略图，没有新增任何第三方库。


### 1.2.0（2026-12-06）

界面双语。

- 全部界面文字做成中英两套：主界面、菜单、对话框、属性表、网络存储、压缩包、
  使用说明、关于、免责与许可，以及网络层的错误提示
- **首页顶栏右侧加语言胶囊**（中文时显示 `EN`，英文时显示 `中`），点一下原地切换，
  留在当前目录；其它页面顶栏也有，点了回首页
- 选择记在 SharedPreferences；第一次打开跟系统语言，中文系统给中文，其它给英文
- 英文日期用 `Dec 6` / `Dec 6, 2025`，不再出现「12月6日」
- 顺手修：网络浏览页在根目录时，第二行原来重复显示配置名，现在显示 `/`

本版实测（真机 Redmi K80 至尊版，Android 15）：

| 项 | 结果 |
|---|---|
| 中文界面 | 首页 / 搜索 / 压缩包 / 关于 / 帮助 逐页截图核对，无英文残留 |
| 英文界面 | 同上五页，无中文残留（文件夹名、文件名属于用户数据，不翻） |
| 切回中文 | `--es lang zh` 与界面切换都正常 |
| WebDAV 自测 | 英文模式下 `list=3 mkdir=ok put=ok get=21B mv=ok verify=ok rm=ok` 全过 |
| 错误提示 | 连不存在的 FTP 端口，提示为 `Can't connect:` 换行接系统原文 |

### 1.1.0（2026-12-06）

第一次带网络与压缩包。

- 新增 SMB / WebDAV / FTP / SFTP 四种网络存储，配置可存多组
- 新增 ZIP / RAR 查看与解压（RAR 用 junrar 8.1.2，RAR5 格式也能读）
- 使用说明补「网络存储」「压缩包」两节；关于页与 README 的联网口径同步改写

本版实测（真机 Redmi K80 至尊版，Android 15）：

| 项 | 结果 |
|---|---|
| WebDAV | `list=3 mkdir=ok put=ok get=21B mv=ok verify=ok rm=ok` 全过 |
| FTP | 同上全过（PASV 数据连接，固定端口） |
| SFTP | 同上全过（jsch） |
| ZIP | `listed=4 out=4 files=4 bytes=24022` 与源包逐字节对得上 |
| RAR5 | `out=3 files=3 bytes=21011` 与源包逐字节对得上 |
| SMB | `list=4 mkdir=ok put=ok get=21B mv=ok verify=ok rm=ok` 全过，服务端是 Windows 11 自带共享（强制签名开、拒绝非加密访问开） |

SMB 这一项修好了三个叠在一起的问题，记在这里免得以后又踩：

1. `new BaseConfiguration(false)` 会让 `getMinimumVersion()` 返回 null，连接时抛空指针，
   报成 `Failed to connect: 0.0.0.0<00>`，看着像网络不通。jcifs-ng 2.1.10 只有传 `true`
   才会把方言版本设成 SMB1 / SMB210。
2. Android 自带的 `org.bouncycastle` 只有 provider、没有 asn1 包，`NtlmContext` 一初始化就
   `NoClassDefFoundError`。这里按常量池引用裁出 157 个类（`tools/make_bc_min.py`，150 KB），
   只留 asn1 与 util。
3. `jcifs.util.Crypto.getMD4()` 要 `org.bouncycastle.jce.provider.BouncyCastleProvider`，
   Android 上没有；而 NTLMv2 的 NT 哈希必须 MD4。于是自己写了 `Md4Digest`（六组标准向量验过）
   配一个只注册 MD4 的 `MiniCrypto`，用 `Crypto.initProvider()` 注入。

代价是 APK 多了 53 KB（728.8 → 780.8 KB），全是第 2 条的 dex。

## 联网口径

不联网也能用：本地浏览、搜索、改名、压缩包全部离线。会发网络请求的只有两处——

1. 你自己添加并点进去的网络存储（连哪个服务器、什么时候连，都由你决定）
2. 你按「检查更新」时向 GitHub 读一次公开版本号，8 秒超时，不带设备标识

除此之外不上传、不收集、无广告，也没有统计与崩溃上报。`AndroidManifest.xml` 里
只有 `INTERNET` 一条网络权限，`ACCESS_NETWORK_STATE` 都不申请。

## 许可

MIT License，全文见 [LICENSE](LICENSE)。APK 里也放了一份 `assets/LICENSE`，
解包能查到。

本软件以 MIT 许可发布。欢迎任何人 fork、修改、再分发——包括做成你自己的版本，
都不用事先告知作者。官方构建只在本仓库的 Releases 发布；其它账号下的同名项目
由各自的作者维护，版本号与构建也由他们决定。

许可要求就两条，两样都在这份包里：上面那行版权署名（永远的兰兰 / Lanlan Eternal），
和 MIT 许可全文（`LICENSE` 文件，安装包内也带了一份）。

## 已知限制（不是没做，是 Android 不让）

| 限制 | 说明 |
|---|---|
| `/Android/data`、`/Android/obb` | Android 11 起，即使有「所有文件访问权限」也读不到，只有 root 能进。ES、MT 现在同样进不去 |
| 「所有文件访问权限」 | 首次打开要手动授一次。上不了 Google Play，自用侧载没问题 |
| 分类浏览要媒体权限 | Android 13 起，图片 / 视频 / 音频要 `READ_MEDIA_*`，实测这一条「所有文件访问」替代不了：不给就返回空列表。点进去会弹一次系统框，给过就记住 |
| 网络存储的密码 | 明文存在应用私有目录里，别的应用读不到，但手机 root 后能看到。没有做加密 |
| WinZip AES 加密的 ZIP | 只做了 PKWARE 传统加密（ZipCrypto）。`.zip` 里带 AES 标记的会明确提示解不开，不会静默出错 |
| ZIP64（超大包） | 中央目录读到 zip64 标记时退回系统实现，加密条目就只能遗憾了 |
| 回收站占的地方 | 在内部存储的 `.sextant_trash`，跟原文件同一块空间。手机存储很紧的时候，先清一次回收站 |

## 构建

需要 JDK 17、Android SDK（build-tools 34、platforms/android-34、cmdline-tools）。
SDK 与签名文件放在仓库外面，用环境变量指过来：

```bash
# 第三方 jar 不放进仓库，先拉一次（约 1.6 MB）
python tools/fetch_libs.py

export SEXTANT_ANDROID_BUILD=/path/to/android-build   # 含 dl/jdk-*、sdk/、*.keystore
export SEXTANT_KS_PASS=你的签名口令
python tools/build_apk.py 1.2.0 12000
```

`SEXTANT_ANDROID_BUILD` 下要能找到 `dl/jdk-17.0.13+11`、`sdk/`；签名文件默认取
同目录的 `lanlan.keystore`，别名 `lanlan`，可用 `SEXTANT_KS`、`SEXTANT_KS_ALIAS` 覆盖。

手工链：javac → d8 → aapt2 → 合并 dex → zipalign → apksigner。
不依赖 Gradle / AndroidX，用 framework 自带的 ListView 与 AlertDialog。

d8 用 `sdk/cmdline-tools/latest/lib/r8.jar`，不用 build-tools 自带的 `d8.bat`——
后者是 R8 8.2.2-dev，处理 jsch 的匿名内部类（`Channel$1`，`inner_name_index=0`）会抛
内部 NPE，整个 dex 编译失败。

中间产物落在 `%TEMP%\sextant_build`，因为 aapt2 在 Windows 上遇到中文路径会报
`failed to open directory`（其实是编码问题）。

## 自测入口

Activity 之间靠 intent 转发，方便用 adb 直接落到某一页（InfoActivity 不对外导出）：

```bash
# 存储分析（--ez dup true 直接跑重复文件扫描）
adb shell am start -n cn.lanlan.sextant/.MainActivity --es page analyze --es path /sdcard
# 存储分析操作项自测（回收站不计入、文件/文件夹移进回收站与还原，结果为 an ALL PASS）
adb shell am start -n cn.lanlan.sextant/.MainActivity --es page analyze --es path /sdcard/Download --ez atest true
# 截图用：扫完自动弹出第一行的操作菜单 / 删除确认（dir 或 file）
adb shell am start -n cn.lanlan.sextant/.MainActivity --es page analyze --es path /sdcard/Download --es amenu file
# 内置查看器
adb shell am start -n cn.lanlan.sextant/.MainActivity --es page view --es path /sdcard/x.jpg
# 文本编辑器：追加一行、保存、再读回来核对编码（日志 SextantSelfTest）
adb shell am start -n cn.lanlan.sextant/.MainActivity --es page text \
  --es path /sdcard/x.txt --ez selftest true
# 分类浏览：img / vid / aud / doc / dl，日志会报这一类查出多少条
adb shell am start -n cn.lanlan.sextant/.MainActivity --es cat vid
# 加密压缩包：--es pass 预置密码
adb shell am start -n cn.lanlan.sextant/.MainActivity --es page zip --es path /sdcard/x.zip \
  --ez selftest true --es pass 你的密码
# 标签页：--ez tab true 直接开三页
# 存储卡入口：--ez volopen true 自动点一下内部存储根上的「SD 卡」行
# 关于页（--ez check true 会自动点一次检查更新）
adb shell am start -n cn.lanlan.sextant/.MainActivity --es page about --ez check true
# 关于页直接滚到底（MIUI 连 input swipe 都拦，只能让页面自己滚）
adb shell am start -n cn.lanlan.sextant/.MainActivity --es page about --ez atend true
# 用浏览器看手机：--ez shareon true 进去就开始共享；--ez shareoff true 请求停止
adb shell am start -n cn.lanlan.sextant/.MainActivity --es dir /sdcard/Download \
  --ez share true --ez shareon true
# 使用说明 / 免责与许可
adb shell am start -n cn.lanlan.sextant/.MainActivity --es page help
adb shell am start -n cn.lanlan.sextant/.MainActivity --es page legal
# 直接落到某个目录
adb shell am start -n cn.lanlan.sextant/.MainActivity --es dir /sdcard/Download
# 指定界面语言（MIUI 没开「USB 调试（安全设置）」时 input tap 被拦，只能靠这个）
adb shell am start -n cn.lanlan.sextant/.MainActivity --es dir /sdcard --es lang en
# 直接落到搜索态（MIUI 拦 input tap，敲不进字，只能这么进）
adb shell am start -n cn.lanlan.sextant/.MainActivity --es dir /sdcard --es search 备忘
# 网络存储：type 0=SMB 1=WebDAV 2=FTP 3=SFTP，末段 1 表示进去自动跑一遍增删改查，
# 第 9 段可选，是显示名（留空就用地址）
adb shell am start -n cn.lanlan.sextant/.MainActivity --es page net \
  --es quick '1|127.0.0.1|8099|/|lan|sextant||1'
# 压缩包：--ez selftest true 会自己解压到 _selftest_out 并把结果写进 logcat
adb shell am start -n cn.lanlan.sextant/.MainActivity --es page zip \
  --es path /sdcard/Download/x.zip --ez selftest true
# 截图用：读完直接进到压缩包里的某一层（MIUI 拦 input tap，点不了文件夹）
adb shell am start -n cn.lanlan.sextant/.MainActivity --es page zip \
  --es path /sdcard/Download/x.zip --es sub '夜巡者EP6加长版/夜巡者EP6/'
# 文件操作自测：复制、同名冲突、移动、回收站收进与还原、压缩、改名规则、
# 收藏增删与去重、到顶判定
# 结果同样写 SextantSelfTest，最后一行是 ALL PASS 或 FAIL n
adb shell am start -n cn.lanlan.sextant/.MainActivity --ez ztest true
# 位置记忆：滚到第 6 项、钻进最近的子目录、再返回，日志里看 got 是不是落回那一项附近
adb shell am start -n cn.lanlan.sextant/.MainActivity --es dir /sdcard/我的文件 \
  --ez backpos true --ei at 6
# 收藏：把当前目录前三项收进收藏夹（看行上的 ★），或直接弹出收藏夹
adb shell am start -n cn.lanlan.sextant/.MainActivity --es dir /sdcard/我的文件 --ez favadd true
adb shell am start -n cn.lanlan.sextant/.MainActivity --ez favlist true
# 解压走正式那条路：密码不对会弹「密码不对」，对了才有「解压完成」
adb shell am start -n cn.lanlan.sextant/.MainActivity --es page zip \
  --es path /sdcard/x.zip --es pass 你的密码 --ez exttest true
# 定位到某个文件（外部跳转接口，别的程序也能这么调）
adb shell am start -n cn.lanlan.sextant/.MainActivity --es show "/sdcard/Download/a.mp3"
# 选中第一个文件并把菜单弹出来；--ei ownsend 0 直接递给 LanSplice 直传
# （1 夜车厢 / 2 墨吟 / 3 言札）；加 --ei ownn 3 一次递前三个文件（只有直传能整批接）
adb shell am start -n cn.lanlan.sextant/.MainActivity --es dir /sdcard/Download --ei select 1 --ez selmenu true
adb shell am start -n cn.lanlan.sextant/.MainActivity --es dir /sdcard/Download --ei ownsend 0 --ei ownn 3
# 排序：设成「按时间、倒序」并落到当前目录；--ez sortdbg true 把读到的值写进 SextantSort
adb shell am start -n cn.lanlan.sextant/.MainActivity --es dir /sdcard/Download --es sort 2 --ez asc false
adb shell am start -n cn.lanlan.sextant/.MainActivity --es dir /sdcard/Download --ez sortdbg true
# 外观三档：dark / light / auto
adb shell am start -n cn.lanlan.sextant/.MainActivity --es theme dark
# 回收站页；或者塞几项进去再看
adb shell am start -n cn.lanlan.sextant/.MainActivity --es page trash
adb shell am start -n cn.lanlan.sextant/.MainActivity \
  --es trashadd "/sdcard/a.jpg|/sdcard/b.jpg"
# 截图用：进来就选中前 3 项 / 直接弹某个对话框 / 预先塞好剪贴板
adb shell am start -n cn.lanlan.sextant/.MainActivity --es dir /sdcard --ei select 3
adb shell am start -n cn.lanlan.sextant/.MainActivity --es demo rename
#   demo 可选 rename / delete / zip / theme
adb shell am start -n cn.lanlan.sextant/.MainActivity \
  --es clip "/sdcard/a.jpg|/sdcard/b.jpg" --ez cut true
# 打开方式：直接弹那个应用列表
adb shell am start -n cn.lanlan.sextant/.MainActivity --es openwith /sdcard/x.m4a
adb logcat -s SextantSelfTest
```

注意 `am start` 复用已在栈里的 Activity，读不到新 extra，**测之前先 force-stop**。
带空格的路径不要在 `--es` 里直接写 —— adb 把参数拼成一条命令行，空格会被设备端
shell 重新切分，路径就断了。要么换成不含空格的名字，要么整条命令外面再套一层单引号。

## 目录

```
src/
  AndroidManifest.xml   权限、Activity、FileBridge 声明
  MainActivity.java     界面、浏览、多选、菜单、复制粘贴、批量改名、打开方式
  InfoActivity.java     关于 / 使用说明 / 免责与许可
  NetActivity.java      网络存储配置列表
  NetBrowseActivity.java 网络存储浏览（下载 / 上传 / 改名 / 删除）
  ArchiveActivity.java  ZIP / RAR 查看与解压
  TrashActivity.java    回收站（还原 / 彻底删 / 清空）
  AnalyzeActivity.java  存储分析（目录占比 / 大文件 / 重复文件）
  ViewerActivity.java   内置看图与文本查看（缩放、翻页、编码识别）
  Scanner.java          扫盘引擎（显式栈，不递归；重复文件三道筛）
  Tabs.java             标签页状态与本地持久化
  Hash.java             SHA-256 / MD5
  ZipCrypt.java         带密码 ZIP 的中央目录解析与 PKWARE 解密
  EntryAdapter.java     ListView 适配器（行布局代码拼，无 XML；图片走缩略图）
  Entry.java            列表项
  L.java                界面语言（L.t("中文","English")）
  Ui.java               配色与主题、dp、图标绘制（无图片资源）
  Ops.java              批量复制/移动/压缩，带字节进度与同名策略
  Trash.java            回收站索引与搬运
  Fav.java              收藏夹
  FileOp.java           单个文件的复制/移动/删除/重命名/唯一命名/mime
  FileBridge.java       自写的最小 FileProvider（framework 没有）
  Remote.java           网络存储配置（协议、主机、端口、路径、账号）
  Store.java            四种协议共用的接口
  Http.java             自己写的 HTTP 客户端（PROPFIND 走不了 HttpURLConnection）
  DavStore.java         WebDAV
  FtpStore.java         FTP（PASV，控制与数据两条连接）
  SftpStore.java        SFTP（jsch）
  SmbStore.java         SMB（jcifs-ng）
  res/values/           配色与主题
  res/mipmap-*/         启动图标（tools/make_icon.py 生成）
  assets/LICENSE        许可原文，打进 APK
libs/                   第三方 jar（tools/fetch_libs.py 拉，不进仓库）
tools/
  build_apk.py          构建（javac → d8 → aapt2 → zipalign → apksigner）
  fetch_libs.py         下载四个 jar
  prep_libs.py          剥掉 multi-release / module-info，d8 才肯吃
  make_icon.py          图标
  dav_server.py         WebDAV 自测服务端（8099）
  ftp_server.py         FTP 自测服务端（2121 / PASV 2122）
  SftpTestServer.java   SFTP 自测服务端（Apache MINA SSHD，2222）
  mk_enc_zip.py         造一个 ZipCrypto 加密包，用来测解密路径
  mk_smb_share.ps1      建 SMB 测试共享与账号（要管理员）
  setup_smb_test.bat    上面那个的提权入口，双击跑
```

## 下一步

1. 回收站按删除前的目录分组，翻起来比一长条清楚
2. 双栏 / 平板分屏，拖拽移动
3. 文本查看器能改能存（现在只能看）
4. 自己压一个加密包发出去（需求少，排在后面）
5. 网格视图（图片多的目录一屏看更多）

---

© 永远的兰兰 · Lanlan Eternal

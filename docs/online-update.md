# 在线更新与发布

入口为设置中的“关于与更新日志”，或首页底部的小字“检查更新”按钮（直接打开更新页并开始检查）。仅用户点击检查或下载时连接更新服务器，不后台轮询、不自动下载、不上传通知、配置或设备信息。

## 客户端流程

1. 从根目录 `app-config.json` 的随包副本读取 GitHub Releases API 和备用 catalog 地址。
2. **优先检查 GitHub Releases**：读取公开 Release 列表，跳过草稿，定位同一 Release 中的 `catalog.json` 与 APK 资产，并校验 tag 必须等于 `v<versionName>`。当前 Release 流程使用预发布标记，因此客户端直接读取 Releases 列表，不依赖只返回稳定版的 `/releases/latest`。
3. GitHub 请求失败、限流或找不到完整有效资产时，才回退到旧更新服务器 catalog；若 GitHub 正常返回当前版本，则不会用旧服务器的较低版本覆盖结果。手动检查严格检查协议字段、包名和正整数版本，较高 `versionCode` 才提供更新；相同或更低版本不降级，系统版本不足单独提示。
3. 用户点击“下载并安装”后串行流式写入私有更新目录，支持取消和重试；进度按百分比变化更新，不将 APK 读入内存。下载与校验完成后自动进入安装准备流程。
4. 核验目录声明的大小、SHA-256、APK 包名、版本名称/编号、最低 SDK 和当前签名证书。签名证书比对使用 Android 包管理器；APK 签名的完整密码学验证仍由系统安装器执行。
5. 下载完成后再次核验文件元数据、签名证书和当前已安装版本。未授权时打开系统安装来源设置，用户授权后返回更新页点击“允许安装更新”继续；随后通过只读 FileProvider URI 交给系统确认。Android 不允许普通应用静默覆盖安装，最终仍需用户在系统安装器确认。

离开页面、Activity 销毁或暂停中的检查/下载会取消旧请求，清除监听和迟到回调。一个页面只持有一个串行工作线程和一个 APK 缓存，未交给安装器的文件在关闭后删除；交给安装器的文件保留，下次检查按总配置的保留期限清理。旋转后不自动重新检查、下载或重放安装动作。更新会使应用进程和服务重建，安装后需在三星真机检查无障碍、通知监听、Shizuku 和原生卡片恢复，不能保证服务始终在线。

备用服务器的 HTTPS/HTTP 重定向始终限于原协议、主机、端口和项目目录。GitHub 主源仅允许固定的 GitHub API、github.com Release 资产及 GitHub Release 资产 CDN；下载重定向仍限制在这些受信主机。catalog 中的 APK 文件名必须与同一 Release 的资产名称一致。APK 下载后还会校验大小、SHA-256、包名、版本、最低 SDK 和已安装应用签名。

## 服务端 schema 1

catalog 保持服务端协议的原字段名称：

| 字段 | 约定 |
|---|---|
| `schemaVersion` | 固定整数 `1` |
| `packageName` | `io.github.flipcover.controls` |
| `versionCode` | 正整数，判断新版；发布编号是其十进制字符串 |
| `versionName` | 展示版本名称，与 APK 相同 |
| `minSdk` | 最低 Android API 等级，与 APK 相同 |
| `changelog` | 更新说明字符串，支持换行 |
| `apkPath` | 相对 catalog 所在目录的 APK 路径 |
| `apkSize` | APK 字节数 |
| `sha256` | APK 的 SHA-256，64 位小写十六进制字符串 |

固定 catalog 为 `/appversion/v1/ZFlip5/catalog.json`；构建 69 的 APK 路径为 `releases/69/flipcover-0.18.11.apk`。读取 catalog 时不使用本地缓存。404、403、超时、协议错误和校验失败各自提示，不显示为“已是最新版”。

服务器先完整保存两个文件，再原子切换发布指针。历史已发布 APK 保留下载，避免读到旧 catalog 后切换版本导致失败；已发布编号不可复用。取消发布和关闭客户端下载仍由服务端控制，客户端不调用管理接口。

## 生成与发布

今后主应用安装包统一按以下目录交付，路径相对于项目根目录：

| 构建类型 | 交付目录 | APK 文件名 |
| --- | --- | --- |
| Release，含更新测试基线 | `dist/update-release/<versionCode>/` | `flipcover-<versionName>.apk` |
| debug | `dist/update-debug/<versionCode>/` | `flipcover-<versionName>-debug.apk` |

两种目录都包含 APK 和同目录的 `catalog.json`。目录编号、包名、版本名称/编号和最低 SDK 必须与实际 APK 一致，大小和 SHA-256 从最终签名文件计算；catalog 沿用 schema 1，`apkPath` 按服务端约定写为 `releases/<versionCode>/<APK文件名>`。交付前验证 APK 签名和 catalog 一致性。

`Cache/build-output.nosync/` 是构建缓存，最终下载入口必须指向上表的版本目录，不再将新 APK 零散放在 `dist/` 根目录。已有历史包不自动搬移。两种构建继续使用同包名和同正式签名；低版本更新测试通过临时构建覆盖生成，不降低源码正式版本，也不覆盖已发布版本目录。

从项目根目录运行（Windows 使用 `gradlew.bat`）：

```sh
./gradlew :app:prepareUpdateRelease
```

准备任务需要 Node.js 24、正式签名和干净工作区；先执行 Release 构建、单元测试与 Lint，再由 `tools/project/release.mjs` 使用官方 aapt/apksigner 读取真实 APK 身份、验证签名并与既有正式证书对照。版本和最低 SDK 来自 APK，更新说明匹配实际版本，大小和 SHA-256 流式读取最终文件。

完整交付先在 `Cache/build-output.nosync/project/` 准备，校验后移入 `dist/update-release/<versionCode>/`，包含 APK、catalog、release-manifest.json 和 RELEASE.md。已有版本目录一律拒绝覆盖；源码变化、校验失败或进程错误不发布不完整目录。锁和临时文件按会话释放，中断后的单个遗留锁须确认没有准备进程后清理。

已有版本复核（设置 ANDROID_HOME 和 JDK，Windows 同命令）：

```sh
node tools/project/release.mjs verify dist/update-release/84
```

`dist/update-debug/` 与 `dist/update-release/` 整目录由 Git 忽略，APK、catalog、版本清单和说明均保留本地或作为独立发布附件；私钥不入库。版本清单记录准备时源码提交和设备检查状态，设备验收完成前不宣称正式发布已通过。完整流程及标签位置见 [工程流程](engineering-workflow.md)。

debug 使用 `:app:assembleDebug` 构建后，按上表命名整理到 `dist/update-debug/<versionCode>/` 并生成实际对应的 catalog；不要以 Release 产物替代 debug 包或只复制旧 catalog。测试基线采用临时版本名称时，catalog 的更新说明须明确标记测试用途。

现有更新服务器：在服务器创建 APK 类型项目 `ZFlip5`、项目版本 `v1`，以 `versionCode` 为发布编号上传该目录内的两个文件，再手动发布。本机准备命令只生成产物；签名私钥不能上传到文件分发服务器。

GitHub 全云端分发：推送与 Gradle versionName 一致的 `v<versionName>` 标签后，工作流自动完成检查、正式签名打包、配套文件生成和 GitHub 预发布。发布前重新核验同次 artifact 的 APK 签名、身份、源码提交及哈希；上传后再下载复核，不覆盖旧资产。凭据和恢复规则见 [云端流程](engineering-workflow.md#全云端-github-apk)。GitHub Release 同时就是客户端主更新源：同一 Release 中必须包含 `catalog.json`、`flipcover-<versionName>.apk`、`release-manifest.json` 和 `RELEASE.md`。客户端从 Releases API 自动发现最新有效版本并下载同一 Release 的 APK，不需要同步更新旧服务器 catalog。后续新包必须递增 versionCode。

## 旧服务器备用源（可选）

旧服务器 `https://pi.eternally.bid:38083/appversion/v1/ZFlip5/catalog.json` 现在只作为 GitHub 主源不可用时的备用源。即使停机，也不影响客户端从 GitHub 检查和下载更新；只有 GitHub 主源同时不可用时，备用检查才会失败。

## GitHub 自动部署到旧服务器（可选）

标签构建在正式签名 APK、catalog、版本清单和 GitHub 预发布全部成功后，才可选择执行 `deploy-update-server` 作业。该作业默认关闭，不会因普通 main 推送自动改动线上目录。启用后通过固定 SSH 主机密钥的 SFTP 上传 APK，再通过 SSH 校验远端 SHA-256 并原子替换 `catalog.json`；旧版本 APK 保留，版本号不可回退或复用。最后从应用配置中的 HTTPS catalog URL 重新读取线上目录，逐字段核对版本、路径、大小和哈希。

首次配置：

1. 在 GitHub 仓库 Settings → Environments 创建 `update-server` 环境。
2. 在仓库 Variables 设置 `ENABLE_UPDATE_SERVER_DEPLOYMENT=true`，并设置 `UPDATE_SERVER_HOST`、`UPDATE_SERVER_USER`、`UPDATE_SERVER_PORT` 和 `UPDATE_SERVER_ROOT`。
3. 在 `update-server` 环境 Secrets 设置 `UPDATE_SERVER_SSH_PRIVATE_KEY` 和 `UPDATE_SERVER_KNOWN_HOSTS`。known_hosts 必须来自服务商提供或经独立指纹核验的服务器主机公钥；非 22 端口条目格式为 `[主机名]:端口 ssh-ed25519 ...`。不要把私钥、密码或主机密钥写入源码、Issue 或聊天。
4. `UPDATE_SERVER_ROOT` 必须是服务器上实际映射到 `https://pi.eternally.bid:38083/appversion/v1/ZFlip5/` 的绝对目录；目录下应由 Web 服务提供 `catalog.json` 和 `releases/<versionCode>/<APK文件名>`。SSH 账号需要受限写入该项目目录，并允许执行 `mkdir`、`mv`、`sha256sum`；SFTP 单独账号若不能执行原子切换命令则不满足此部署器的要求。
5. 建议为 `update-server` 环境启用人工审批。第一次运行先在测试项目/备份目录验证路径映射，再开启自动发布。

部署器先读取现有线上 catalog，若线上版本高于待发布版本、相同 versionCode 却对应不同 APK 哈希，或 HTTPS catalog 无法读取，都会拒绝部署。APK 先上传并核对哈希，最后才切换 catalog；如果最终线上 HTTPS 回读失败，作业会失败并保留日志，需检查服务端映射/缓存，不会伪报发布成功。

该部署作业只用于同步旧服务器备用源，不是 GitHub 主更新发布的必要步骤。如果当前更新服务器只有网页管理面板、没有 SSH/SFTP 与受限目录权限，可以保持该作业关闭；不要把网页登录密码放入 GitHub Secrets 后猜测接口。

## 验证入口

```sh
./gradlew :app:assembleDebug :app:assembleRelease :app:testDebugUnitTest :app:lintDebug :app:assembleDebugAndroidTest :app:prepareUpdateRelease
```

在明确选定的可丢弃模拟器安装主包和设备端测试包后执行 `app-update` 场景，测试运行器拒绝物理设备：

```sh
adb -s emulator-5582 shell am instrument -w -e scenario app-update io.github.flipcover.controls.test/io.github.flipcover.controls.UiSmokeInstrumentation
```

本地检查覆盖流式大小/哈希、取消、目录字段与路径、真实已签名 APK 元数据、签名证书比较及页面取消。三星外屏系统授权、安装器路由、成功覆盖安装后的配置/服务/原生卡片保留，需要独立物理真机验证。

## 更新操作区

更新卡片仅保留一行两个按钮：主按钮根据状态提供检查、下载或安装；处理期间显示进度状态并禁用重复操作，第二按钮用于取消。发现可安装新版后第二按钮为“重新检查”，其他空闲状态为“返回”。安装授权和系统安装确认仍由用户处理；返回首页快捷入口不会自动下载或安装。

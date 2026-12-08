/** 应用内隐私政策全文页（内容与官网 https://nexioschedule.icu/privacy.html 保持一致） */
package com.haooz.chedule.ui.activities

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.haooz.chedule.i18n.L
import com.haooz.chedule.i18n.L10n
import com.haooz.chedule.ui.components.pageTopExtra
import com.haooz.chedule.ui.components.text.miuix.Text as Text
import com.haooz.chedule.ui.utils.screenWidthDp
import com.haooz.softglass.shape.ContinuousRoundedRectangle
import com.haooz.nexioui.card.Card
import com.haooz.nexioui.scaffold.Scaffold
import com.haooz.nexioui.topappbar.CollapsibleTopAppBarDefaults
import com.haooz.nexioui.topappbar.SharedScrollBehavior
import com.haooz.nexioui.topappbar.collapsibleTopInset
import com.haooz.nexioui.theme.NexioTheme
import com.haooz.nexioui.scrollhaptic.scrollEndHaptic
import com.haooz.nexioui.scrolledge.scrollEdge

// 权限表第三列的「必需 / 可选」标签：数据与 PolicyTable 的着色判断复用同一实例
private val TAG_REQUIRED = L("必需", "Required", "必需", "必需", "必須")
private val TAG_OPTIONAL = L("可选", "Optional", "可選", "可選", "任意")

private val POLICY_SECTIONS: List<PolicySection> = listOf(
    PolicySection(
        title = L("一、引言与适用范围", "1. Introduction and Scope", "一、引言與適用範圍", "一、引言與適用範圍", "1. はじめに・適用範囲"),
        blocks = listOf(
            PolicyBlock.Para(
                L("感谢您使用 Daijin 人声分离（以下简称「本应用」）。本应用是一款完全本地运行的人声分离工具，遵循《中华人民共和国个人信息保护法》《中华人民共和国网络安全法》等法律法规，以合法、正当、必要和诚信原则处理您的信息。", "Thank you for using Daijin Voice (the App). The App is a fully on-device vocal separation tool. It complies with the Personal Information Protection Law of the PRC, the Cybersecurity Law of the PRC and other regulations, and processes your information under the principles of legality, legitimacy, necessity and good faith.", "感謝您使用 Daijin 人聲分離（以下簡稱「本應用」）。本應用是一款完全本地運行的人聲分離工具，遵循《中華人民共和國個人資訊保護法》《中華人民共和國網路安全法》等法律法規，以合法、正當、必要和誠信原則處理您的資訊。", "感謝您使用 Daijin 人聲分離（以下簡稱「本應用」）。本應用是一款完全本地運行的人聲分離工具，遵循《中華人民共和國個人資訊保護法》《中華人民共和國網路安全法》等法律法規，以合法、正當、必要和誠信原則處理您的資訊。", "Daijin 音声分離（以下「本アプリ」）をご利用いただきありがとうございます。本アプリは完全に端末内で動作するボーカル分離ツールであり、中華人民共和国個人情報保護法・サイバーセキュリティ法などの法令を遵守し、合法・正当・必要・誠実の原則に従って情報を取り扱います。")
            ),
            PolicyBlock.Note(
                L("核心承诺：本应用不联网上传任何用户数据。您的音频、视频、分离结果、任务记录与设置全部仅保存在设备本地；没有账号体系，不要求注册或登录，不收集任何可识别您个人身份的信息。", "Core promise: the App never uploads any user data. Your audio, video, separation results, job history and settings stay only on your device. There is no account system, no registration or login, and no collection of personally identifiable information.", "核心承諾：本應用不聯網上傳任何用戶資料。您的音訊、視訊、分離結果、任務記錄與設定全部僅儲存在裝置本地；沒有賬號體系，不要求註冊或登入，不收集任何可識別您個人身份的資訊。", "核心承諾：本應用不聯網上傳任何用戶資料。您的音訊、視訊、分離結果、任務記錄與設定全部僅儲存在裝置本地；沒有賬號體系，不要求註冊或登入，不收集任何可識別您個人身份的資訊。", "核心のお約束：本アプリはユーザーデータを一切アップロードしません。音声・動画・分離結果・タスク履歴・設定はすべて端末内にのみ保存されます。アカウント制度はなく、登録・ログインも不要で、個人を特定できる情報も収集しません。")
            ),
        ),
    ),
    PolicySection(
        title = L("二、开发者信息与联系方式", "2. Developer and Contact", "二、開發者資訊與聯絡方式", "二、開發者資訊與聯繫方式", "2. 開発者情報と連絡先"),
        blocks = listOf(
            PolicyBlock.Bullets(
                listOf(
                    L("应用名称：Daijin 人声分离", "App name: Daijin Voice", "應用名稱：Daijin 人聲分離", "應用名稱：Daijin 人聲分離", "アプリ名：Daijin 音声分離"),
                    L("应用包名：com.daijin.voiceext", "App package name: com.daijin.voiceext", "應用包名：com.daijin.voiceext", "應用包名：com.daijin.voiceext", "アプリのパッケージ名：com.daijin.voiceext"),
                    L("开发者：黛槿（Daijincy）", "Developer: Daijincy", "開發者：黛槿（Daijincy）", "開發者：黛槿（Daijincy）", "開発者：Daijincy"),
                    L("联系渠道：GitHub 仓库 Issues（github.com/Daijincy/DaijinVoiceExtraction）", "Contact: GitHub repository Issues (github.com/Daijincy/DaijinVoiceExtraction)", "聯絡渠道：GitHub 倉庫 Issues（github.com/Daijincy/DaijinVoiceExtraction）", "聯繫渠道：GitHub 倉庫 Issues（github.com/Daijincy/DaijinVoiceExtraction）", "連絡先：GitHub リポジトリ Issues（github.com/Daijincy/DaijinVoiceExtraction）"),
                    L("开源许可：AGPL-3.0（界面参考并移植自 NexioSchedule，AGPL-3.0）", "License: AGPL-3.0 (UI ported from NexioSchedule, AGPL-3.0)", "開源許可：AGPL-3.0（介面參考並移植自 NexioSchedule，AGPL-3.0）", "開源許可：AGPL-3.0（介面參考並移植自 NexioSchedule，AGPL-3.0）", "ライセンス：AGPL-3.0（UI は NexioSchedule（AGPL-3.0）から移植）"),
                )
            ),
        ),
    ),
    PolicySection(
        title = L("三、我们如何处理您的信息", "3. How We Handle Your Information", "三、我們如何處理您的資訊", "三、我們如何處理您的信息", "3. 情報の取り扱い"),
        blocks = listOf(
            PolicyBlock.Sub(L("1. 音频 / 视频与分离结果（仅本地）", "1. Audio / video and results (on-device only)", "1. 音訊／視訊與分離結果（僅本地）", "1. 音訊／視頻與分離結果（僅本地）", "1. 音声／動画と分離結果（端末内のみ）")),
            PolicyBlock.Para(
                L("您通过系统文件选择器导入的音频或视频，仅在设备内存与本应用私有目录中解码、裁剪与推理；分离产出的人声 / 伴奏文件写入本应用私有目录，可由您导出到系统文档。上述内容不会离开设备，本应用没有任何上传通道。", "Audio or video you pick via the system file picker is decoded, trimmed and inferred only in device memory and the App's private directory. Separated vocal / instrumental files are written to the App's private directory and can be exported by you to system documents. None of this leaves the device; the App has no upload channel.", "您透過系統檔案選擇器匯入的音訊或視訊，僅在裝置記憶體與本應用私有目錄中解碼、裁剪與推理；分離產出的人聲／伴奏檔案寫入本應用私有目錄，可由您匯出到系統文件。上述內容不會離開裝置，本應用沒有任何上傳通道。", "您透過系統檔案選擇器導入的音訊或視頻，僅在裝置記憶體與本應用私有目錄中解碼、裁剪與推理；分離產出的人聲／伴奏檔案寫入本應用私有目錄，可由您導出到系統文件。上述內容不會離開裝置，本應用沒有任何上傳通道。", "システムのファイルピッカーで選択した音声／動画は、端末メモリと本アプリの私有ディレクトリ内でのみデコード・トリミング・推論されます。分離されたボーカル／伴奏ファイルは私有ディレクトリに書き込まれ、お客様自身でシステムドキュメントへエクスポートできます。これらが端末外に出ることはなく、本アプリにアップロード経路はありません。")
            ),
            PolicyBlock.Sub(L("2. 模型权重（仅下载，不上传）", "2. Model weights (download only, never uploaded)", "2. 模型權重（僅下載，不上傳）", "2. 模型權重（僅下載，不上傳）", "2. モデル重み（ダウンロードのみ）")),
            PolicyBlock.Para(
                L("本应用唯一的网络行为是从公开仓库（GitHub Releases 及其加速镜像）下载开源模型权重文件，并在本地以 SHA-256 校验完整性。下载请求不携带任何个人信息、设备标识或用户内容；您也可以完全离线，通过本地导入自行准备权重。", "The App's only network activity is downloading open-source model weight files from public repositories (GitHub Releases and its acceleration mirrors), verified locally with SHA-256. Download requests carry no personal information, device identifiers or user content. You may also stay fully offline and import weights locally.", "本應用唯一的網路行為是從公開倉庫（GitHub Releases 及其加速鏡像）下載開源模型權重檔案，並在本地以 SHA-256 校驗完整性。下載請求不攜帶任何個人資訊、裝置標識或用戶內容；您也可以完全離線，透過本地匯入自行準備權重。", "本應用唯一的網路行為是從公開倉庫（GitHub Releases 及其加速鏡像）下載開源模型權重檔案，並在本地以 SHA-256 校驗完整性。下載請求不攜帶任何個人資訊、裝置標識或用戶內容；您也可以完全離線，透過本地導入自行準備權重。", "本アプリ唯一のネットワーク動作は、公開リポジトリ（GitHub Releases とその加速ミラー）からオープンソースのモデル重みをダウンロードし、SHA-256 で完全性を検証することです。ダウンロード要求に個人情報・端末識別子・ユーザー内容は一切含まれません。完全オフラインでローカルインポートすることも可能です。")
            ),
            PolicyBlock.Sub(L("3. 设置与任务记录（仅本地）", "3. Settings and job history (on-device only)", "3. 設定與任務記錄（僅本地）", "3. 設置與任務記錄（僅本地）", "3. 設定とタスク履歴（端末内のみ）")),
            PolicyBlock.Para(
                L("主题、材质档位、触感、推理线程等偏好与任务历史仅写入本应用私有存储，卸载即删除。本应用不读取通讯录、短信、通话记录、位置、日历或其他应用的数据。", "Preferences such as theme, material level, haptics and inference threads, plus job history, are stored only in the App's private storage and are removed on uninstall. The App does not read contacts, SMS, call logs, location, calendar or other apps' data.", "主題、材質檔位、觸感、推理執行緒等偏好與任務歷史僅寫入本應用私有儲存，解除安裝即刪除。本應用不讀取通訊錄、簡訊、通話記錄、位置、日曆或其他應用的資料。", "主題、材質檔位、觸感、推理線程等偏好與任務歷史僅寫入本應用私有儲存，卸載即刪除。本應用不讀取通訊錄、短信、通話記錄、位置、日曆或其他應用的資料。", "テーマ・材質レベル・触覚・推論スレッドなどの設定とタスク履歴は本アプリの私有ストレージにのみ保存され、アンインストール時に削除されます。連絡先・SMS・通話履歴・位置情報・カレンダー・他アプリのデータは読み取りません。")
            ),
        ),
    ),
    PolicySection(
        title = L("四、权限使用说明", "4. Permissions", "四、權限使用說明", "四、權限使用說明", "4. 権限の説明"),
        blocks = listOf(
            PolicyBlock.Bullets(
                listOf(
                    L("网络（INTERNET）：仅用于下载模型权重，可在下载完成后断网使用全部功能。", "INTERNET: used only to download model weights; all features work offline afterwards.", "網路（INTERNET）：僅用於下載模型權重，可在下載完成後斷網使用全部功能。", "網路（INTERNET）：僅用於下載模型權重，可在下載完成後斷網使用全部功能。", "INTERNET：モデル重みのダウンロードのみに使用。ダウンロード後はオフラインで全機能を利用可能。"),
                    L("振动（VIBRATE）：可选的触感反馈，可在设置中关闭。", "VIBRATE: optional haptic feedback, can be disabled in settings.", "振動（VIBRATE）：可選的觸感回饋，可在設定中關閉。", "振動（VIBRATE）：可選的觸感反饋，可在設置中關閉。", "VIBRATE：任意の触覚フィードバック。設定で無効化可能。"),
                    L("文件读取：通过系统文件选择器（SAF）按需授权单个文件，不申请全盘存储权限。", "File access: per-file grant via the system file picker (SAF); no broad storage permission is requested.", "檔案讀取：透過系統檔案選擇器（SAF）按需授權單個檔案，不申請全盤儲存權限。", "文件讀取：透過系統檔案選擇器（SAF）按需授權單個文件，不申請全盤儲存權限。", "ファイル読み取り：システムのファイルピッカー（SAF）でファイルごとに許可。広範なストレージ権限は要求しません。"),
                )
            ),
            PolicyBlock.Note(
                L("本应用不申请定位、相机、麦克风、通讯录、日历、蓝牙等任何与功能无关的权限。", "The App requests no location, camera, microphone, contacts, calendar, Bluetooth or other unrelated permissions.", "本應用不申請定位、相機、麥克風、通訊錄、日曆、藍芽等任何與功能無關的權限。", "本應用不申請定位、相機、麥克風、通訊錄、日曆、藍牙等任何與功能無關的權限。", "位置情報・カメラ・マイク・連絡先・カレンダー・Bluetooth など、機能に関係のない権限は一切要求しません。")
            ),
        ),
    ),
    PolicySection(
        title = L("五、您的权利与政策更新", "5. Your Rights and Updates", "五、您的權利與政策更新", "五、您的權利與政策更新", "5. お客様の権利とポリシー更新"),
        blocks = listOf(
            PolicyBlock.Para(
                L("由于全部数据仅存于您的设备，您可随时在历史页删除任务与结果、在设置中清除缓存，或卸载应用以彻底删除全部数据。政策如有更新将随应用版本发布并在仓库公示；继续使用即视为同意更新后的政策。", "Because all data lives only on your device, you may delete jobs and results in the history page, clear caches in settings, or uninstall the App to remove everything. Policy updates ship with app versions and are published in the repository; continued use constitutes acceptance.", "由於全部資料僅存於您的裝置，您可隨時在歷史頁刪除任務與結果、在設定中清除快取，或解除安裝應用以徹底刪除全部資料。政策如有更新將隨應用版本發布並在倉庫公示；繼續使用即視為同意更新後的政策。", "由於全部資料僅存於您的裝置，您可隨時在歷史頁刪除任務與結果、在設置中清除緩存，或卸載應用以徹底刪除全部資料。政策如有更新將隨應用版本發布並在倉庫公示；繼續使用即視為同意更新後的政策。", "すべてのデータはお客様の端末内にのみ存在するため、履歴ページでタスクと結果を削除したり、設定でキャッシュを消去したり、アンインストールですべてを削除できます。ポリシー更新はアプリ版本とともにリポジトリで公示され、継続利用は更新後のポリシーへの同意とみなされます。")
            ),
        ),
    ),
)

@Composable
fun PrivacyPolicyScreen(
    scrollBehavior: SharedScrollBehavior? = null,
) {

    val listState = rememberLazyListState()
    val isTablet = screenWidthDp() >= 600
    // 平板按屏宽在 20~128dp 间线性放大：600dp 屏=20dp，1200dp 及以上封顶 128dp
    val tabletHorizontalPadding = if (isTablet) {
        val widthDp = screenWidthDp()
        ((widthDp - 600).coerceIn(0, 600) / 600f * 108 + 20).dp
    } else 16.dp

    Scaffold(
        topBar = {}
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .scrollEdge(listState, scrollBehavior)
                    .scrollEndHaptic(
                        hapticFeedbackType = HapticFeedbackType.TextHandleMove
                    )
                    .collapsibleTopInset(scrollBehavior)
                    .then(
                        scrollBehavior?.let { Modifier.nestedScroll(it.nestedScrollConnection) }
                            ?: Modifier
                    ),
                contentPadding = PaddingValues(
                    start = tabletHorizontalPadding,
                    end = tabletHorizontalPadding,
                    top = paddingValues.calculateTopPadding() +
                        CollapsibleTopAppBarDefaults.CollapsedHeight +
                        pageTopExtra(isTablet, hasSmallTitle = false),
                    bottom = 60.dp
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Column(modifier = Modifier.fillMaxWidth().padding(start = 14.dp, bottom = 8.dp)) {
                        Text(
                            text = L("Daijin 人声分离 隐私政策", "Daijin Voice Privacy Policy", "Daijin 人聲分離 隱私政策", "Daijin 人聲分離 私隱政策", "Daijin 音声分離 プライバシーポリシー")(),
                            fontSize = 24.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = NexioTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = L("生效日期：2026 年 10 月 2 日\n更新日期：2026 年 11 月 16 日", "Effective date: October 2, 2026\nLast updated: November 16, 2026", "生效日期：2026 年 10 月 2 日\n更新日期：2026 年 11 月 16 日", "生效日期：2026 年 10 月 2 日\n更新日期：2026 年 11 月 16 日", "施行日：2026 年 10 月 2 日\n更新日：2026 年 11 月 16 日")(),
                            fontSize = 13.sp,
                            color = NexioTheme.colorScheme.onSurfaceVariantActions
                        )
                    }
                }

                itemsIndexed(POLICY_SECTIONS, key = { index, _ -> "policy_section_$index" }) { _, section ->
                    PolicySectionCard(section)
                }

                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = L(
                                "本政策自 2026 年 10 月 2 日起生效，最近更新于 2026 年 12 月 8 日 · Daijin 人声分离",
                                "This policy is effective as of October 2, 2026 and was last updated on December 8, 2026 · Daijin Voice",
                                "本政策自 2026 年 10 月 2 日起生效，最近更新於 2026 年 12 月 8 日 · Daijin 人聲分離",
                                "本政策自 2026 年 10 月 2 日起生效，最近更新於 2026 年 12 月 8 日 · Daijin 人聲分離",
                                "本ポリシーは2026年10月2日から施行され、最終更新日は2026年12月8日です · Daijin 音声分離",
                            )(),
                            fontSize = 12.sp,
                            color = NexioTheme.colorScheme.onSurfaceVariantActions,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun PolicySectionCard(section: PolicySection) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        insideMargin = PaddingValues(0.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 10.dp)) {
            Text(
                text = section.title(),
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = NexioTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(17.dp))
            section.blocks.forEach { block ->
                PolicyBlockView(block)
            }
        }
    }
}

@Composable
internal fun PolicyBlockView(block: PolicyBlock) {
    when (block) {
        is PolicyBlock.Para -> {
            Text(
                text = block.text(),
                fontSize = 14.sp,
                lineHeight = 23.sp,
                color = NexioTheme.colorScheme.onSurfaceVariantActions
            )
            Spacer(modifier = Modifier.height(12.dp))
        }

        is PolicyBlock.Sub -> {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = block.text(),
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = NexioTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(8.dp))
        }

        is PolicyBlock.Bullets -> {
            block.items.forEach { item ->
                Row(modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
                    Box(
                        modifier = Modifier
                            .padding(top = 8.dp)
                            .width(5.dp)
                            .height(5.dp)
                            .background(
                                NexioTheme.colorScheme.primary,
                                ContinuousRoundedRectangle(2.5f.dp)
                            )
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = item(),
                        fontSize = 14.sp,
                        lineHeight = 23.sp,
                        color = NexioTheme.colorScheme.onSurfaceVariantActions
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
        }

        is PolicyBlock.Note -> {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        NexioTheme.colorScheme.primary.copy(alpha = 0.08f),
                        com.haooz.softglass.shape.ContinuousRoundedRectangle(12.dp)
                    )
                    .padding(16.dp)
            ) {
                Text(
                    text = block.text(),
                    fontSize = 13.sp,
                    lineHeight = 22.sp,
                    color = NexioTheme.colorScheme.onSurfaceVariantActions
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
        }

        is PolicyBlock.Table -> {
            PolicyTable(block.rows)
        }

        is PolicyBlock.Code -> {
            Text(
                text = block.text,
                fontSize = 12.sp,
                lineHeight = 20.sp,
                fontFamily = FontFamily.Monospace,
                color = NexioTheme.colorScheme.onSurfaceVariantActions,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        NexioTheme.colorScheme.primary.copy(alpha = 0.08f),
                        com.haooz.softglass.shape.ContinuousRoundedRectangle(12.dp)
                    )
                    .padding(14.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))
        }

        is PolicyBlock.Raw -> {
            Text(
                text = block.text,
                fontSize = 14.sp,
                lineHeight = 23.sp,
                color = NexioTheme.colorScheme.onSurfaceVariantActions
            )
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun PolicyTable(rows: List<List<L10n>>) {
    Column(modifier = Modifier.fillMaxWidth()) {
        rows.forEachIndexed { index, row ->
            if (index > 0) {
                Spacer(modifier = Modifier.height(16.dp))
            } else {
                Spacer(modifier = Modifier.height(4.dp))
            }
            Column(modifier = Modifier.fillMaxWidth()) {
                // 第一列：权限 / 服务名
                Text(
                    text = row.getOrNull(0)?.invoke() ?: "",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = NexioTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(6.dp))
                // 第二列：用途说明
                Text(
                    text = row.getOrNull(1)?.invoke() ?: "",
                    fontSize = 13.sp,
                    lineHeight = 21.sp,
                    color = NexioTheme.colorScheme.onSurfaceVariantActions
                )
                // 第三列：必需 / 可选（权限表）
                val third = row.getOrNull(2)
                if (third === TAG_REQUIRED || third === TAG_OPTIONAL) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = third.invoke(),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (third === TAG_REQUIRED) NexioTheme.colorScheme.primary
                        else NexioTheme.colorScheme.onSurfaceVariantActions
                    )
                }
            }
            if (index < rows.lastIndex) {
                Spacer(modifier = Modifier.height(16.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(NexioTheme.colorScheme.onSurfaceVariantActions.copy(alpha = 0.12f))
                )
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
    }
}
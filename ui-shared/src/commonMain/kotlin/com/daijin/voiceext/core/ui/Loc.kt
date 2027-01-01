package com.daijin.voiceext.core.ui

import com.haooz.chedule.i18n.AppLang
import com.haooz.chedule.i18n.AppLanguage

/**
 * 轻量内联文案：按当前 AppLanguage.resolved 取对应语种。
 * 无需维护 key 表：调用处四种语言并排写，漏翻一眼可见；
 * 读取的是 snapshot state，设置页切语言后自动重组。
 *
 * 用法：`L("分离", "分離", "分離", "Separate")`
 */
fun L(zh: String, tw: String = zh, ja: String = zh, en: String = zh): String =
    when (AppLanguage.resolved) {
        AppLang.ZH -> zh
        AppLang.ZH_TW, AppLang.ZH_HK -> tw
        AppLang.JA -> ja
        AppLang.EN -> en
    }

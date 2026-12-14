package com.mitahv.mobile

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.content.res.Resources
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalContext
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mitahv.mobile.data.AppProxyStore
import com.mitahv.mobile.data.HvAuthCookies
import com.mitahv.mobile.data.PersistentCookieJar
import com.mitahv.mobile.model.AppAppearance
import com.mitahv.mobile.model.AppProxySettings
import com.mitahv.mobile.model.ProxyType
import java.util.UUID
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProxySettingsScreenTest {
    private val instrument = InstrumentationRegistry.getInstrumentation()

    /**
     * 从登录页保存代理并取消第二次编辑，核对代理和未提交的登录表单分别保留。
     * 参数：无。返回：[Unit]。
     * Callers: AndroidJUnit4 测试运行器。
     */
    @Test fun loginKeepsItsDraftWhileProxyIsSavedAndEdited() = withSession(false) { res, store ->
        edit(res.getString(R.string.app_username), "fixture-login")
        edit(res.getString(R.string.app_password), "fixture-secret")
        click(res.getString(R.string.proxy_title))
        click(res.getString(R.string.proxy_enabled))
        edit(res.getString(R.string.proxy_host), "proxy.invalid")
        edit(res.getString(R.string.proxy_port), "9000")
        click(res.getString(R.string.game_ui_save))
        waitFor { nodes().any { it.isEditable && it.text?.contains("fixture-login") == true } }
        click(res.getString(R.string.app_show_password))
        waitFor { nodes().any { it.isEditable && it.text?.contains("fixture-secret") == true } }
        val expected = AppProxySettings(true, ProxyType.HTTP, "proxy.invalid", 9000)
        assertEquals(expected, store.read())

        click(res.getString(R.string.proxy_title))
        waitFor { nodes().any { it.isEditable && it.text?.contains("proxy.invalid") == true } }
        click(ProxyType.SOCKS5.name)
        edit(res.getString(R.string.proxy_host), "discard.invalid")
        click(res.getString(R.string.app_back))
        waitFor { nodes().any { it.isEditable && it.text?.contains("fixture-login") == true } }
        assertEquals(expected, store.read())
    }

    /**
     * 从应用设置切换至匿名 SOCKS5，关闭后重新打开，服务器保持可编辑且认证栏可见。
     * 参数：无。返回：[Unit]。
     * Callers: AndroidJUnit4 测试运行器。
     */
    @Test fun signedInSettingsReopensAndDisablesTheSavedProxy() = withSession(true) { res, store ->
        click(res.getString(R.string.app_settings))
        click(res.getString(R.string.proxy_title))
        waitFor { nodes().any { it.isEditable && it.text?.contains("stored.invalid") == true } }
        click(ProxyType.SOCKS5.name)
        click(res.getString(R.string.game_ui_save))
        waitFor { store.read().type == ProxyType.SOCKS5 }
        val saved = AppProxySettings(true, ProxyType.SOCKS5, "stored.invalid", 1080)
        assertEquals(saved, store.read())
        click(res.getString(R.string.proxy_title))
        waitFor { nodes().any { it.isEditable && it.text?.contains("1080") == true } }
        click(res.getString(R.string.proxy_enabled))
        click(res.getString(R.string.game_ui_save))
        waitFor { !store.read().enabled }
        assertEquals(saved.copy(enabled = false), store.read())
        click(res.getString(R.string.proxy_title))
        waitFor { nodes().any { it.isCheckable && !it.isChecked && it.isVisibleToUser } }
        checkFields(res, http = false)
        assertTrue(nodes().any { it.isEditable && it.text?.contains("stored.invalid") == true })
    }

    /**
     * 核对停用时保存完整配置、重新进入、临时切换协议及再次启用的行为。
     * 参数：无。返回：[Unit]。Callers: AndroidJUnit4 测试运行器。
     */
    @Test fun disabledProxyCanBeConfiguredBeforeEnabling() = withSession(false) { res, store ->
        click(res.getString(R.string.proxy_title))
        checkFields(res, http = true)
        edit(res.getString(R.string.proxy_host), "draft.invalid")
        edit(res.getString(R.string.proxy_port), "3128")
        edit(res.getString(R.string.proxy_username), "fixture-user")
        edit(res.getString(R.string.proxy_password), "fixture-password")
        click(res.getString(R.string.game_ui_save))
        val draft = AppProxySettings(false, ProxyType.HTTP, "draft.invalid", 3128, "fixture-user", "fixture-password")
        waitFor { store.read() == draft }
        click(res.getString(R.string.proxy_title))
        checkFields(res, http = true)
        waitFor { nodes().any { it.isEditable && it.text?.contains("fixture-user") == true } }
        click(res.getString(R.string.app_show_password))
        waitFor { nodes().any { it.isEditable && it.text?.contains("fixture-password") == true } }
        click(ProxyType.SOCKS5.name)
        checkFields(res, http = false)
        assertTrue(nodes().none { it.text?.contains("fixture-") == true })
        click(ProxyType.HTTP.name)
        checkFields(res, http = true)
        assertTrue(nodes().any { it.isPassword && it.text?.contains("fixture-password") != true })
        click(res.getString(R.string.proxy_enabled))
        click(res.getString(R.string.game_ui_save))
        waitFor { store.read().enabled }
        assertEquals(draft.copy(enabled = true), store.read())
    }

    /**
     * 检查空白主机只允许在停用状态保存，避免将无效的服务器应用到网络请求。
     * 参数：无。返回：[Unit]。Callers: AndroidJUnit4 测试运行器。
     */
    @Test fun emptyHostIsAllowedOnlyWhileOff() = withSession(false) { res, store ->
        click(res.getString(R.string.proxy_title))
        click(res.getString(R.string.proxy_enabled))
        click(res.getString(R.string.game_ui_save))
        waitFor { nodes().any { it.hasLabel(res.getString(R.string.proxy_invalid_host)) } }
        assertEquals(AppProxySettings(), store.read())
        click(res.getString(R.string.proxy_enabled))
        click(res.getString(R.string.game_ui_save))
        waitFor { nodes().any { it.hasLabel(res.getString(R.string.app_username)) } }
        assertEquals(AppProxySettings(), store.read())
    }

    /**
     * 在只含空白配置的独立组件中验证开关及协议切换不会移动表单。
     * 参数：无。返回：[Unit]。Callers: AndroidJUnit4 测试运行器。
     */
    @Test fun formKeepsItsLayoutAcrossSwitches() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var res: Resources
            scenario.onActivity { activity ->
                res = activity.resources
                activity.setContent {
                    MaterialTheme(colorScheme = rememberAppColors(AppAppearance(), dark = false)) {
                        ProxySettingsScreen(AppProxySettings(), { error("Unexpected save") }, { error("Unexpected back") })
                    }
                }
            }
            val ui = instrument.uiAutomation
            /** 读取四个字段的位置。参数：无。返回：[List]，按控件顺序排列的 [Rect]。Callers: formKeepsItsLayoutAcrossSwitches。 */
            fun bounds(): List<Rect> {
                ui.waitForIdle(420, 5000)
                val tree = nodes()
                return listOf(R.string.proxy_host, R.string.proxy_port, R.string.proxy_username, R.string.proxy_password).map { id ->
                    val field = tree.first { it.hasLabel(res.getString(id)) }
                    Rect().also(field::getBoundsInScreen)
                }
            }
            checkFields(res, http = true)
            val initial = bounds()
            if (InstrumentationRegistry.getArguments().getString("capture") == "proxy") {
                val image = requireNotNull(ui.takeScreenshot())
                java.io.File(instrument.targetContext.getExternalFilesDir(null), "proxy-empty.png").outputStream().use {
                    check(image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
                }
                image.recycle()
            }
            click(res.getString(R.string.proxy_enabled))
            assertEquals(initial, bounds())
            click(ProxyType.SOCKS5.name)
            checkFields(res, http = false)
            assertEquals(initial, bounds())
        }
    }

    /**
     * 核对两个协议与四个输入框始终可见，认证栏仅在 HTTP 下允许输入。
     * @param res [Resources]，当前界面的本地化资源。
     * @param http [Boolean]，是否预期 HTTP 认证字段可编辑。
     * @return [Unit]，等待可访问节点与预期配置一致。
     * Callers: signedInSettingsReopensAndDisablesTheSavedProxy、disabledProxyCanBeConfiguredBeforeEnabling、formKeepsItsLayoutAcrossSwitches。
     */
    private fun checkFields(res: Resources, http: Boolean) = waitFor {
        val tree = nodes()
        val fields = listOf(R.string.proxy_host, R.string.proxy_port, R.string.proxy_username, R.string.proxy_password)
        ProxyType.entries.all { type -> tree.any { it.hasLabel(type.name) } } && fields.all { id ->
            val label = tree.firstOrNull { it.hasLabel(res.getString(id)) } ?: return@all false
            val field = generateSequence(label) { it.parent }.firstOrNull { it.isEditable || !it.isEnabled }
            val editable = http || id == R.string.proxy_host || id == R.string.proxy_port
            field != null && field.isEnabled == editable
        }
    }

    /**
     * 在独立首选项和内存 HTTP 响应上挂载真实应用入口。
     * @param signedIn [Boolean]，为真时注入测试账号和已有的 HTTP 代理配置。
     * @param run 接收当前语言的 [Resources] 和测试 [AppProxyStore] 的断言。
     * @return [Unit]，测试结束后移除专用的首选项。
     * Callers: ProxySettingsScreenTest.kt:loginKeepsItsDraftWhileProxyIsSavedAndEdited、signedInSettingsReopensAndDisablesTheSavedProxy、
     * disabledProxyCanBeConfiguredBeforeEnabling、emptyHostIsAllowedOnlyWhileOff。
     */
    private fun withSession(signedIn: Boolean, run: (Resources, AppProxyStore) -> Unit) {
        val namespace = "proxy-ui-${UUID.randomUUID()}"
        val files = mutableSetOf<String>()
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var store: AppProxyStore
                lateinit var resources: Resources
                scenario.onActivity { activity ->
                    val isolated = object : ContextWrapper(activity) {
                        /** 保留测试配置作用域。参数：无。返回：[Context]。Callers: AppProxyStore、PersistentCookieJar。 */
                        override fun getApplicationContext(): Context = this

                        /**
                         * 隔离每一类应用首选项。
                         * @param name [String]，应用使用的文件名。
                         * @param mode [Int]，Android 文件访问方式。
                         * @return [SharedPreferences]，本次测试专用的首选项文件。
                         * Callers: AppProxyStore、PersistentCookieJar、AppPreferences。
                         */
                        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
                            val file = "$namespace-$name"
                            files += file
                            return activity.getSharedPreferences(file, mode)
                        }
                    }
                    resources = activity.resources
                    store = AppProxyStore(isolated)
                    val jar = PersistentCookieJar(isolated)
                    if (signedIn) {
                        jar.replaceHvSession(requireNotNull(HvAuthCookies.fromHeader("ipb_member_id=987654; ipb_pass_hash=fixture")), emptyList())
                        check(jar.saveDisplayName("987654", "Forum Fixture"))
                        store.save(AppProxySettings(true, ProxyType.HTTP, "stored.invalid", 1080, "fixture", "secret"))
                    }
                    val client = OkHttpClient.Builder().addInterceptor { chain ->
                        val html = """<div id="navbar"><div id="child_Character"><div onclick="document.location='?s=Character&amp;ss=ch'"></div></div>
                            <div id="child_Bazaar"><div onclick="document.location='?s=Bazaar&amp;ss=is'"></div></div>
                            <div id="child_Battle"><div onclick="document.location='?s=Battle&amp;ss=ar'"></div></div></div>
                            <div id="mainpane"><table id="attr_table"></table></div>"""
                        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                            .code(200).message("OK").body(html.toResponseBody()).build()
                    }.build()
                    activity.setContent {
                        CompositionLocalProvider(LocalContext provides isolated) {
                            ObeliskApp(jar, activity.window, client)
                        }
                    }
                }
                run(resources, store)
            }
        } finally {
            files.forEach(instrument.targetContext::deleteSharedPreferences)
        }
    }

    /**
     * 按活动窗口中的可访问名称触发点击操作。
     * @param label [String]，按钮文本或图标的可访问名称。
     * @return [Unit]。Callers: 本类各代理界面测试。
     */
    private fun click(label: String) = waitFor {
        val match = nodes().firstOrNull { it.hasLabel(label) } ?: return@waitFor false
        generateSequence(match) { it.parent }.firstOrNull { it.isClickable && it.isEnabled }
            ?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
    }

    /**
     * 替换一个带标签文本框的内容。
     * @param label [String]，文本框的本地化标签。
     * @param value [String]，合成测试输入。
     * @return [Unit]。Callers: loginKeepsItsDraftWhileProxyIsSavedAndEdited、disabledProxyCanBeConfiguredBeforeEnabling。
     */
    private fun edit(label: String, value: String) = waitFor {
        val match = nodes().firstOrNull { it.hasLabel(label) } ?: return@waitFor false
        val field = generateSequence(match) { it.parent }.firstOrNull { it.isEditable && it.isEnabled }
        field?.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value)
        }) == true
    }

    /**
     * 识别 Compose 合并语义后的标签。
     * @receiver [AccessibilityNodeInfo]，当前节点。
     * @param label [String]，目标标签。
     * @return [Boolean]，文本、说明或输入提示中包含完整标签时为真。
     * Callers: click、edit、checkFields、emptyHostIsAllowedOnlyWhileOff 和 formKeepsItsLayoutAcrossSwitches.bounds。
     */
    private fun AccessibilityNodeInfo.hasLabel(label: String): Boolean = isVisibleToUser &&
        listOf(text, contentDescription, hintText).any { item ->
            item?.toString()?.split('\n', ',')?.any { it.trim() == label } == true
        }

    /**
     * 取得当前活动窗口及其后代，包括全屏对话框。
     * 参数：无。返回：[List]，最新的 [AccessibilityNodeInfo] 节点。
     * Callers: click、edit、checkFields、formKeepsItsLayoutAcrossSwitches.bounds 以及本类界面测试的显示断言。
     */
    private fun nodes(): List<AccessibilityNodeInfo> {
        val automation = instrument.uiAutomation
        if (Build.VERSION.SDK_INT >= 34) automation.clearCache()
        val root = automation.rootInActiveWindow ?: return emptyList()
        val result = mutableListOf(root)
        var index = 0
        while (index < result.size) {
            val node = result[index++]
            (0 until node.childCount).mapNotNullTo(result) { node.getChild(it) }
        }
        return result
    }

    /**
     * 等待 Compose 重新布局或异步界面更新。
     * @param condition 返回 [Boolean] 的断言或控件操作。
     * @return [Unit]，条件满足时结束等待。
     * Callers: click、edit、checkFields 和本类界面测试。
     */
    private fun waitFor(condition: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 6000
        do {
            if (condition()) return
            SystemClock.sleep(50)
        } while (SystemClock.elapsedRealtime() < deadline)
        throw AssertionError("Timed out waiting for proxy UI")
    }
}

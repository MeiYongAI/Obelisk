package com.mitahv.mobile.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.Cache
import okhttp3.CacheControl
import okhttp3.Dispatcher
import okhttp3.brotli.BrotliInterceptor
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.HttpUrl
import okhttp3.CookieJar
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import com.mitahv.mobile.model.BattleAction
import com.mitahv.mobile.model.BazaarSectionsForm
import com.mitahv.mobile.model.CharacterSectionsPage
import com.mitahv.mobile.model.HvNavigation
import com.mitahv.mobile.model.HvRoute
import com.mitahv.mobile.model.HvWorld
import com.mitahv.mobile.model.HvSite
import com.mitahv.mobile.model.HvStaminaRecovery
import com.mitahv.mobile.model.HvWallet
import com.mitahv.mobile.model.NativeAction
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

internal class HentaiVerseClient(
    cookieJar: CookieJar,
    private val site: HvSite = HvSite.Main,
    httpClient: OkHttpClient = OkHttpClient(),
    scriptCache: Cache? = null,
    pageCache: Cache? = null,
    private val monsterGifts: MonsterGiftStore? = null,
) {
    private val pageCacheStore = pageCache
    private val client = httpClient.newBuilder().apply {
        interceptors().add(0, BrotliInterceptor)
    }
        // GET responses may be served or revalidated according to the server's
        // cache headers. Mutating requests are forced through mutationClient below.
        // This keeps revisiting an unchanged page cheap without making stale POST
        // results authoritative.
        .cache(pageCache)
        .cookieJar(cookieJar)
        .followRedirects(true)
        .callTimeout(30, TimeUnit.SECONDS)
        .addNetworkInterceptor { chain ->
            HvEndpointPolicy.check(chain.request())
            chain.proceed(chain.request())
        }
        .build()
    private val scriptClient = client.newBuilder()
        .cache(scriptCache)
        .addNetworkInterceptor(HvScriptCaches.cookieVaryInterceptor)
        .build()
    // Normal page navigation keeps its HTTP cache and connection pool, but never queues behind assets.
    private val pageClient = client.newBuilder()
        .dispatcher(Dispatcher(client.dispatcher.executorService))
        .build()
    // A burst of same-host icons or dictionaries can occupy every normal dispatcher slot.
    // Keep actions and authoritative battle refreshes off that queue, reusing the same connections.
    private val interactiveClient = client.newBuilder()
        .dispatcher(Dispatcher(client.dispatcher.executorService))
        .build()
    // 实时耐久随装备概览读取，避免在普通图片和后台字典之后排队。
    private val interactiveScriptClient = scriptClient.newBuilder().dispatcher(interactiveClient.dispatcher).build()
    private val mutationClient = interactiveClient.newBuilder()
        .cache(null)
        .retryOnConnectionFailure(false)
        .build()
    // Reuse dictionaries across page switches. A readiness check refreshes mutable equipment details.
    private val supplementalScriptMemoryCache = ConcurrentHashMap<HttpUrl, String>()

    suspend fun fetchHtml(route: HvRoute, world: HvWorld): String = withContext(Dispatchers.IO) {
        execute(Request.Builder()
            .url(route.url(world, site))
            .header("Accept", "text/html,application/xhtml+xml")
            .get()
            .build(), world)
    }

    suspend fun fetchPage(world: HvWorld, url: HttpUrl, forceNetwork: Boolean = false): HvPageResponse = withContext(Dispatchers.IO) {
        val request = NativeRequests.build(world, NativeAction(url, "GET", label = "刷新"), site)
        executePage(if (forceNetwork) request.newBuilder().cacheControl(CacheControl.FORCE_NETWORK).build() else request, world)
    }

    /**
     * 并行读取当前世界菜单中可访问的余额页，并保留单个来源失败时其余来源的结果。
     * @param world [HvWorld]，当前账号选择的世界。
     * @param routes [List]，该世界服务器菜单中已启用的 [HvRoute]。
     * @return [HvWalletRead]，包含本次读取的各项余额和需要重试的错误。
     * Callers: MainActivity.kt:ObeliskApp。
     */
    suspend fun fetchWallet(world: HvWorld, routes: List<HvRoute>): HvWalletRead = withContext(Dispatchers.Default) {
        val available = routes.filter { it.isAvailableIn(world) }
        val fundsPages = when (world) {
            HvWorld.Persistent -> listOf(HvRoute.MoogleMail, HvRoute.Bazaar, HvRoute.Market)
            HvWorld.Isekai -> listOf(HvRoute.Bazaar, HvRoute.Market, HvRoute.MoogleMail)
        }
        val funds = fundsPages.firstOrNull { it in available }
        val lottery = listOf(HvRoute.WeaponLottery, HvRoute.ArmorLottery).firstOrNull { it in available }
        val results = listOfNotNull(funds, lottery).map { route ->
            async {
                val base = route.url(world, site)
                val url = if (route == HvRoute.MoogleMail) base.newBuilder().addQueryParameter("filter", "new").build() else base
                try {
                    val page = fetchPage(world, url, forceNetwork = true)
                    val doc = Jsoup.parse(page.html, page.url.toString())
                    val wallet = HvNavigationParser.parse(doc, world, route, page.url)?.wallet ?: HvWallet(world)
                    val complete = when (route) {
                        HvRoute.MoogleMail -> wallet.credits != null &&
                            (world == HvWorld.Isekai || wallet.hath != null)
                        HvRoute.WeaponLottery, HvRoute.ArmorLottery -> wallet.gp != null
                        else -> wallet.credits != null
                    }
                    val failures = if (complete) emptyList() else listOf(PageParseException())
                    HvWalletRead(wallet, failures)
                } catch (failure: IOException) {
                    HvWalletRead(HvWallet(world), listOf(failure))
                }
            }
        }.awaitAll()
        HvWalletRead(results.fold(HvWallet(world)) { wallet, result -> wallet.merge(result.wallet) }, results.flatMap { it.failures })
    }

    /** Loads a read-only inventory or material market page for one world.
     * @param world HvWorld of the active loadout. @param market Boolean selects market quotes over inventory.
     * @param historyFor Set of materials needing a history lookup, empty for live quotes or stock.
     * @return ForgeSupply parsed from the requested page. Callers: ObeliskApp via LocalAssistantReader.
     */
    suspend fun fetchForgeSupply(world: HvWorld, market: Boolean, historyFor: Set<String> = emptySet()): ForgeSupply = withContext(Dispatchers.Default) {
        val url = if (market) HvRoute.Market.url(world, site).newBuilder().addQueryParameter("screen", "browseitems")
            .addQueryParameter("filter", "ma").build() else HvRoute.ItemInventory.url(world, site)
        val response = fetchPage(world, url, forceNetwork = true)
        if (response.url.host != url.host || !world.containsUrl(response.url) ||
            response.url.queryParameter("ss") != url.queryParameter("ss")) throw PageParseException()
        val supply = parseForgeSupply(response.html, world, url, market)
        if (historyFor.isEmpty() || supply.prices == null) return@withContext supply
        supply.copy(prices = supply.prices.mapValues { (name, quote) ->
            val id = quote.itemId
            if (name !in historyFor || id == null) return@mapValues quote
            val detail = url.newBuilder().addQueryParameter("itemid", id).build()
            val history = fetchPage(world, detail, forceNetwork = true)
            if (history.url.host != url.host || !world.containsUrl(history.url) ||
                listOf("s", "ss", "itemid").any { history.url.queryParameterValues(it) != detail.queryParameterValues(it) })
                throw PageParseException()
            quote.copy(history = parseForgeHistory(history, world, name))
        })
    }

    /** Reads the current item's installed charms for the full-forge view.
     * @param world Active world. @param id Numeric equipment ID. @param name Original equipment name.
     * @return Readout from the matching Armory page, or null if that equipment is inaccessible.
     * Callers: ObeliskApp via LocalEquipmentReader in EquipmentReadoutSheet, StatBreakdown and CharmEditor.
     */
    suspend fun fetchEquipmentReadout(world: HvWorld, id: String, name: String) = withContext(Dispatchers.Default) {
        require(id.toLongOrNull()?.let { it > 0 } == true)
        val target = HvRoute.Armory.url(world, site).newBuilder().addQueryParameter("screen", "modify")
            .addQueryParameter("eqids[]", id).build()
        val page = fetchPage(world, target, forceNetwork = true)
        val doc = Jsoup.parse(page.html)
        val owner = doc.selectFirst("#equipform input[type=hidden][name='eqids[]']")?.attr("value")
        if (owner != id || page.url.host != target.host || !world.containsUrl(page.url)) return@withContext null
        EquipmentReadoutParser.parse(doc.selectFirst("#eqstats"), name, doc.selectFirst("#charmslots"))
    }

    /** Loads the public item and retains its validated URL for sharing.
     * @param link EquipmentLink with the validated URL and world of the shared item.
     * @return EquipmentDetail parsed from the response. Callers: LinkedEquipmentViewer, EquipmentLinkTest.
     */
    suspend fun fetchLinkedEquipment(link: EquipmentLink) = withContext(Dispatchers.Default) {
        val item = EquipmentReadoutParser.parsePublicPage(fetchEquipmentHtml(link))
        item.copy(readout = item.readout.copy(publicUrl = link.url))
    }

    /** 读取一件已穿戴装备的归属信息，只接受当前账号对应的论坛资料链接。
     * @param memberId String，已登录会员 ID。
     * @param world HvWorld，当前游戏世界。
     * @return String?，未装备、正在战斗或无匹配链接时为空。Callers: ObeliskApp、ForumProfileTest。
     */
    suspend fun fetchEquippedMemberName(memberId: String, world: HvWorld): String? = withContext(Dispatchers.Default) {
        val link = readEquipmentOverview(world, true) { doc, _, details ->
            details.failures.firstOrNull()?.let { throw it }
            equippedProfileLink(doc, details.scripts, world.baseUrl(site))
        } ?: return@withContext null
        parseEquipmentMemberName(fetchEquipmentHtml(link), memberId)
    }

    /** 读取限定在给定装备地址的详情页。
     * @param link EquipmentLink，已验证的官方装备链接。
     * @return String，详情页 HTML。Callers: fetchLinkedEquipment、fetchEquippedMemberName。
     */
    private suspend fun fetchEquipmentHtml(link: EquipmentLink): String {
        val scope = HvRequestScope(link.world, link.site, allowJson = false, resourceUrl = link.url)
        val request = Request.Builder().url(link.url).tag(HvRequestScope::class.java, scope)
            .cacheControl(CacheControl.Builder().noStore().build())
            .header("Accept", "text/html,application/xhtml+xml").build()
        return pageClient.newCall(request).awaitBody { response ->
            HvEndpointPolicy.check(response.request)
            if (!response.isSuccessful) throw HvHttpException(response.code)
            response.body?.string() ?: throw PageParseException()
        }
    }

    /** Reads a skill page with the active bar for this persona, rejecting redirects to other pages.
     * @param world HvWorld currently selected. @param url HttpUrl of the skill tree.
     * @return CharacterSectionsPage for that tree. Callers: ObeliskApp via AbilitiesScreen, StatBreakdown and VitalSettings.
     */
    suspend fun fetchAbilityTree(world: HvWorld, url: HttpUrl) = withContext(Dispatchers.Default) {
        val response = fetchPage(world, url, forceNetwork = true)
        val doc = Jsoup.parse(response.html, response.url.toString())
        if (doc.selectFirst("#ability_outer") == null || !world.containsUrl(response.url)) throw PageParseException()
        CharacterSectionsParser.parse(doc, HvRoute.Abilities, world, response.url)
    }

    /** Reads a charm editor without replacing the equipment page or pushing a navigation entry.
     * @param world HvWorld currently selected. @param url HttpUrl from the clicked slot.
     * @return BazaarSectionsForm bound to this world, equipment ID and slot, or throws PageParseException.
     * Callers: ObeliskApp via ArmoryDetailContent and HentaiVerseClientEndpointTest.
     */
    suspend fun fetchArmoryCharm(world: HvWorld, url: HttpUrl): BazaarSectionsForm = withContext(Dispatchers.Default) {
        val slot = url.queryParameterValues("charmslot").singleOrNull()?.toIntOrNull() ?: throw PageParseException()
        val id = url.queryParameterValues("eqids[]").singleOrNull() ?: throw PageParseException()
        if (!world.containsUrl(url) || url.queryParameterValues("s") != listOf(HvRoute.Armory.section) ||
            url.queryParameterValues("ss") != listOf(HvRoute.Armory.subsection) ||
            url.queryParameterValues("screen") != listOf("modify") || slot < 1 ||
            id.toLongOrNull()?.let { it > 0 } != true) throw PageParseException()
        val response = fetchPage(world, url, forceNetwork = true)
        val doc = Jsoup.parse(response.html, response.url.toString())
        if (response.url != world.urlAtSite(url, site) || doc.selectFirst("#armory_outer #equipform #equipmodify_outer") == null)
            throw PageParseException()
        val form = BazaarSectionsParser.parse(doc, HvRoute.Armory, world, response.url).forms
            .singleOrNull { it.armoryCharm?.slot == slot } ?: throw PageParseException()
        val action = form.actions.singleOrNull() ?: throw PageParseException()
        if (action.method != "POST" || action.url != response.url ||
            action.fields.singleOrNull { it.first == "eqids[]" }?.second != id) throw PageParseException()
        form
    }

    suspend fun fetchLotteryDraw(world: HvWorld, url: HttpUrl) = withContext(Dispatchers.Default) {
        val route = when (url.queryParameter("ss")) {
            "lt" -> HvRoute.WeaponLottery
            "la" -> HvRoute.ArmorLottery
            else -> throw PageParseException()
        }
        require(url.queryParameter("s") == route.section && url.queryParameterNames.all { it in setOf("s", "ss", "lottery") })
        val response = fetchPage(world, url)
        BazaarSectionsParser.parse(response.html, route, world, response.url).lottery ?: throw PageParseException()
    }

    /** Reads a mail folder without opening messages. @param world HvWorld target. @param url HttpUrl folder.
     * @param fresh Boolean bypass cached lists. @return MailPageInfo parsed listing. Callers: ObeliskApp, MailAlerts.check.
     */
    suspend fun fetchMailList(world: HvWorld, url: HttpUrl, fresh: Boolean = false) = withContext(Dispatchers.Default) {
        require(url.queryParameter("s") == "Bazaar" && url.queryParameter("ss") == "mm" &&
            url.queryParameter("filter") in setOf("inbox", "read", "sent") && url.queryParameter("mid") == null)
        val response = fetchPage(world, url, forceNetwork = fresh)
        val doc = Jsoup.parse(response.html, response.url.toString())
        require(doc.selectFirst("#mmail_list") != null)
        val mail = requireNotNull(BazaarSectionsParser.parse(doc, HvRoute.MoogleMail, world, response.url).mail)
        require(mail.mode == com.mitahv.mobile.model.MailViewMode.List && mail.folder == url.queryParameter("filter"))
        mail
    }

    /** Reads the persona selector for [world]. Returns null if a fight or riddle prevents lookup.
     * Callers: ObeliskApp configuration editor and HvDataScriptRequestsTest.
     */
    suspend fun fetchBattlePersonas(world: HvWorld): com.mitahv.mobile.model.CharacterPage? = withContext(Dispatchers.Default) {
        val response = fetchPage(world, HvRoute.Character.url(world, site), forceNetwork = true)
        val doc = Jsoup.parse(response.html, response.url.toString())
        if (BattlePageParser.isBattlePage(doc) || RiddlePageParser.isRiddlePage(doc)) return@withContext null
        if (doc.selectFirst("#mainpane #attr_table") == null) throw PageParseException()
        CharacterPageParser.parse(doc)
    }

    /** 读取战前穿戴和实时耐久，下载字典期间在调用方上下文交付当前套装。
     * @param world HvWorld 开战世界。@param onOverview (List<CheckedSlot>) -> Unit 展示本次概览。
     * @return List<CheckedSlot> 当前套装的实时状态。Callers: BattleCheckReader.load。
     */
    suspend fun fetchBattleSlots(world: HvWorld, onOverview: (List<CheckedSlot>) -> Unit): List<CheckedSlot> = coroutineScope {
        val url = HvRoute.Equipment.url(world, site)
        val doc = withContext(Dispatchers.Default) { equipmentDocument(world, url) } ?: throw PageParseException()
        val requests = withContext(Dispatchers.Default) { equipmentDictionaries(doc, world, url) }
        val details = async(Dispatchers.IO) { fetchSupplementalScripts(requests, refresh = true) }
        val slots = withContext(Dispatchers.Default) { battleSlotOverview(doc) }
        if (requests.isNotEmpty()) onOverview(slots)
        val dictionary = details.await()
        dictionary.failures.firstOrNull()?.let { throw it }
        withContext(Dispatchers.Default) {
            battleSlots(slots, doc.select("script").map { it.data() } + dictionary.scripts)
        }
    }

    /** Reads the active equipment set and optional details in one request.
     * @param world HvWorld selected by the player.
     * @param withBonuses Boolean requesting the equipment dictionaries.
     * @param withNavigation Boolean requesting the menu for an equipment page preview.
     * @return BattleEquipmentRead? or null during a battle or riddle.
     * Callers: ObeliskApp overview, OverviewReader and the slot picker.
     */
    suspend fun fetchBattleEquipmentPage(world: HvWorld, withBonuses: Boolean,
        withNavigation: Boolean = false): BattleEquipmentRead? = withContext(Dispatchers.Default) {
        readEquipmentOverview(world, withBonuses) { doc, url, details ->
            val page = try {
                CharacterSectionsParser.parse(doc, HvRoute.Equipment, world, url, details.scripts)
            } catch (_: IllegalArgumentException) {
                throw PageParseException()
            }
            val menu = if (withNavigation) HvNavigationParser.parse(doc, world, HvRoute.Equipment, url) else null
            BattleEquipmentRead(page, details.failures.firstOrNull(), menu)
        }
    }

    /** 获取并校验当前套装概览，排除换装页。
     * @param world HvWorld 目标世界。@param url HttpUrl 该世界的装备页。
     * @return Document? 战斗或谜题期间为空。Callers: fetchBattleSlots、readEquipmentOverview。
     */
    private suspend fun equipmentDocument(world: HvWorld, url: HttpUrl): Document? {
        val response = fetchPage(world, url, forceNetwork = true)
        val doc = Jsoup.parse(response.html, response.url.toString())
        if (BattlePageParser.isBattlePage(doc) || RiddlePageParser.isRiddlePage(doc)) return null
        if (response.url != url || doc.selectFirst("#eqsb") == null || doc.selectFirst("#equipselect_outer") != null)
            throw PageParseException()
        return doc
    }

    /** 筛选当前页面引用的装备字典。
     * @param doc Document 装备概览。@param world HvWorld 目标世界。@param url HttpUrl 装备页地址。
     * @return List<Request> 已校验的字典请求。Callers: fetchBattleSlots、readEquipmentOverview。
     */
    private fun equipmentDictionaries(doc: Document, world: HvWorld, url: HttpUrl): List<Request> =
        HvDataScriptRequests.fromPage(doc, world, site, url).filter { it.url.pathSegments.last().startsWith("equip-") }

    /** 读取装备概览和所需的官方装备字典，不操作装备。
     * @param world HvWorld，目标世界。@param withBonuses Boolean，是否读取装备字典。
     * @param read 处理 Document、页面 HttpUrl 和字典读取结果 HvSupplementalScripts 的函数。
     * @return T?，战斗或谜题期间为空。Callers: fetchBattleEquipmentPage、fetchEquippedMemberName。
     */
    private suspend fun <T> readEquipmentOverview(world: HvWorld, withBonuses: Boolean,
        read: (Document, HttpUrl, HvSupplementalScripts) -> T): T? {
        val url = HvRoute.Equipment.url(world, site)
        val doc = equipmentDocument(world, url) ?: return null
        val details = if (withBonuses) fetchSupplementalScripts(equipmentDictionaries(doc, world, url))
            else HvSupplementalScripts(emptyList(), emptyList())
        return read(doc, url, details)
    }

    suspend fun fetchSupplementalScripts(world: HvWorld, html: String, currentUrl: HttpUrl): HvSupplementalScripts =
        withContext(Dispatchers.IO) {
            fetchSupplementalScripts(HvDataScriptRequests.fromPage(html, world, site, currentUrl))
        }

    /** A complete, memory-only dictionary set is ready to use in the initial page parse. */
    fun cachedSupplementalScripts(requests: List<Request>): List<String>? =
        requests.map { supplementalScriptMemoryCache[it.url] ?: return null }

    /** 按请求顺序读取字典，强制刷新时只使用本次网络响应。
     * @param requests List<Request> 已验证的字典请求。@param refresh Boolean 是否跳过缓存。
     * @return HvSupplementalScripts 成功内容和读取错误。
     * Callers: fetchBattleSlots、readEquipmentOverview、fetchSupplementalScripts、MainActivity.kt:ObeliskApp。
     */
    suspend fun fetchSupplementalScripts(requests: List<Request>, refresh: Boolean = false): HvSupplementalScripts =
        withContext(Dispatchers.IO) {
            val transport = if (refresh) interactiveScriptClient else scriptClient
            val pending = requests.distinctBy { it.url }
                .filter { refresh || !supplementalScriptMemoryCache.containsKey(it.url) }
            val results = coroutineScope {
                pending.map { request ->
                    async {
                        try {
                            val read = if (refresh) request.newBuilder().cacheControl(CacheControl.FORCE_NETWORK).build() else request
                            request.url to Result.success(transport.newCall(read).awaitBody { response ->
                                if (!response.isSuccessful) throw HvHttpException(response.code)
                                HvEndpointPolicy.check(response.request)
                                response.body?.string() ?: throw IOException("Empty HentaiVerse data dictionary")
                            })
                        } catch (failure: IOException) {
                            request.url to Result.failure<String>(failure)
                        }
                    }
                }.awaitAll()
            }
            results.forEach { (url, result) ->
                result.getOrNull()?.let { script ->
                    if (refresh) supplementalScriptMemoryCache[url] = script else supplementalScriptMemoryCache.putIfAbsent(url, script)
                }
            }
            val fetched = results.toMap()
            HvSupplementalScripts(
                scripts = requests.mapNotNull { request ->
                    val result = fetched[request.url]
                    if (result != null) result.getOrNull() else supplementalScriptMemoryCache[request.url]
                },
                failures = requests.mapNotNull { fetched[it.url]?.exceptionOrNull() as? IOException },
            )
        }

    suspend fun fetchImage(world: HvWorld, currentUrl: HttpUrl, imageUrl: HttpUrl): ByteArray = withContext(Dispatchers.IO) {
        client.newCall(HvImageRequests.build(world, site, currentUrl, imageUrl)).awaitBody { response ->
            if (!response.isSuccessful) throw HvHttpException(response.code)
            HvEndpointPolicy.check(response.request)
            response.body?.bytes() ?: throw IOException("Empty HentaiVerse image")
        }
    }

    suspend fun restoreStamina(world: HvWorld, route: HvRoute, recovery: HvStaminaRecovery,
        currentUrl: HttpUrl = route.url(world, site)): HvPageResponse =
        withContext(Dispatchers.IO) { executePage(StaminaRequests.build(world, route, recovery, currentUrl, site), world) }

    suspend fun executeNativeAction(world: HvWorld, action: NativeAction): HvPageResponse =
        withContext(Dispatchers.IO) { executePage(NativeRequests.build(world, action, site), world) }

    suspend fun startArenaChallenge(
        route: HvRoute,
        world: HvWorld,
        challengeId: Int,
        postToken: String,
    ): String = withContext(Dispatchers.IO) {
        val body = FormBody.Builder()
            .add("initid", challengeId.toString())
            .add("postoken", postToken)
            .build()
        execute(
            Request.Builder()
                .url(route.url(world, site))
                .header("Accept", "text/html,application/xhtml+xml")
                .header("Referer", route.url(world, site).toString())
                .post(oneShot(body))
                .build(),
            world,
        )
    }

    suspend fun submitPersonaForm(
        world: HvWorld,
        personaId: String,
        rename: String? = null,
        create: String? = null,
    ): String = withContext(Dispatchers.IO) {
        execute(CharacterRequests.persona(world, personaId, rename, create, site), world)
    }

    suspend fun submitAttributeAllocation(
        world: HvWorld,
        deltas: Map<String, Int>,
    ): String = withContext(Dispatchers.IO) {
        execute(CharacterRequests.attributes(world, deltas, site), world)
    }

    suspend fun submitBattleAction(
        world: HvWorld,
        referer: HttpUrl,
        token: String,
        action: BattleAction,
    ): JSONObject = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("type", "battle")
            .put("method", "action")
            .put("token", token)
            .put("mode", action.mode)
            .put("target", action.target)
            .put("skill", action.skill)
            .toString()
            .toRequestBody(JSON_MEDIA_TYPE)
        val response = execute(
            Request.Builder()
                .url(requireNotNull(world.baseUrl(site).resolve("json")))
                .header("Content-Type", "application/json")
                .header("Referer", referer.toString())
                .post(oneShot(body))
                .build(),
            world,
        )
        runCatching { JSONObject(response) }
            .getOrElse { throw IOException("Invalid battle action response", it) }
    }

    private suspend fun execute(request: Request, world: HvWorld): String = executePage(request, world).html

    /**
     * 使用新闻事件提供的密钥向所选永久区站点请求入场。
     * @param key 已检测到的官方遭遇密钥。
     * @return 权威服务器返回的战斗、验证或游戏页面。
     * Callers: MainActivity.kt:ObeliskApp.enterEncounter。
     */
    suspend fun enterEncounter(key: String): HvPageResponse = withContext(Dispatchers.IO) {
        val world = HvWorld.Persistent
        val url = world.baseUrl(site).newBuilder().addQueryParameter("s", "Battle")
            .addQueryParameter("ss", "ba").addQueryParameter("encounter", key).build()
        executePage(Request.Builder().url(url).header("Accept", "text/html").build(), world, isMutation = true)
    }

    private suspend fun executePage(request: Request, world: HvWorld,
        isMutation: Boolean = request.body?.isOneShot() == true): HvPageResponse {
        val prepared = HvEndpointPolicy.prepare(request, world, site)
        val routed = if (isMutation) {
            prepared.newBuilder()
                .cacheControl(CacheControl.Builder().noCache().noStore().build())
                .build()
        } else {
            prepared
        }
        if (isMutation) pageCacheStore?.evictAll()
        val transport = when {
            isMutation -> mutationClient
            routed.cacheControl.noCache -> interactiveClient
            else -> pageClient
        }
        return transport.newCall(routed).awaitBody { response ->
            if (!response.isSuccessful) throw HvHttpException(response.code)
            HvEndpointPolicy.check(response.request)
            val html = response.body?.string() ?: throw IOException("Empty HentaiVerse response")
            if (response.networkResponse?.code == 200 && response.request.url.queryParameter("ss") == "ml")
                monsterGifts?.record(world, html)
            HvPageResponse(html, response.request.url)
        }
    }

    private companion object {
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}

internal class HvHttpException(val statusCode: Int) : IOException()

internal class PageParseException : IOException()

internal data class HvPageResponse(val html: String, val url: HttpUrl)

internal data class HvSupplementalScripts(val scripts: List<String>, val failures: List<IOException>)

/** The active set comes from the page itself. Only rule equipment data requires complete dictionaries. */
internal data class BattleEquipmentRead(val page: CharacterSectionsPage, val detailFailure: IOException?,
    val navigation: HvNavigation? = null)

internal data class HvWalletRead(val wallet: HvWallet, val failures: List<IOException>)

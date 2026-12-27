package com.phonefuturist.labs.pro

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClient.BillingResponseCode
import com.android.billingclient.api.BillingClient.ProductType
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.phonefuturist.labs.account.AccountRepository
import com.phonefuturist.labs.account.AuthLinks
import com.phonefuturist.labs.bench.SITE
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.time.Instant

/** Tools that belong to Pro. Each can be tried once for free. */
enum class ProFeature { CameraSpeed, CameraVideo, CameraSharpness, CameraXray, VolumeStress, LongThrottle, BatteryRecording, PassportShare }

/**
 * PF Labs Pro. Sold by Google Play here and tied to the PhoneFuturist account when signed in,
 * so it follows the person to other devices.
 *
 * Nothing locks until Google Play has offered Pro for sale at least once ([forSale]): before the
 * products exist, or where Play can't sell them, every tool stays open.
 */
object Pro {
    // Must match src/lib/labs/pro.ts and Play Console.
    const val MONTHLY = "pf_labs_pro"
    const val LIFETIME = "pf_labs_pro_lifetime"

    enum class Note { Pending, Failed, NothingToRestore, Restored }

    var forSale by mutableStateOf(false)
        private set
    /** Bought on this phone's Google account: [MONTHLY], [LIFETIME] or null. */
    var playPlan by mutableStateOf<String?>(null)
        private set
    /** Pro on the signed-in PhoneFuturist account, wherever it was bought. */
    var accountPro by mutableStateOf(false)
        private set
    var monthlyPrice by mutableStateOf<String?>(null)
        private set
    var lifetimePrice by mutableStateOf<String?>(null)
        private set
    var note by mutableStateOf<Note?>(null)
        private set
    private var tried by mutableStateOf<Set<String>>(emptySet())

    val active: Boolean get() = playPlan != null || accountPro
    val locked: Boolean get() = forSale && !active

    private lateinit var app: Context
    private lateinit var prefs: SharedPreferences
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var client: BillingClient? = null
    private var details = mapOf<String, ProductDetails>()
    private var preview = false
    private var syncedFor: String? = null
    private var syncedAt = 0L

    fun init(context: Context) {
        app = context.applicationContext
        prefs = app.getSharedPreferences("pf_pro", Context.MODE_PRIVATE)
        forSale = prefs.getBoolean("for_sale", false)
        playPlan = prefs.getString("play_plan", null)
        accountPro = prefs.getLong("account_until", 0) > System.currentTimeMillis()
        tried = prefs.getStringSet("tried", emptySet())!!.toSet()
    }

    fun canUse(f: ProFeature): Boolean = !locked || f.name !in tried
    /** Shown beside a Pro tool while it's locked. */
    fun tag(f: ProFeature): String? = if (!locked) null else if (f.name in tried) "Pro" else "Try free"

    /** Call when a Pro tool has given its result. Only counts while Pro is on sale and not owned. */
    fun markTried(f: ProFeature) {
        if (!locked || f.name in tried) return
        tried = tried + f.name
        prefs.edit().putStringSet("tried", tried).apply()
    }

    fun show() { note = null; AuthLinks.openScreen.value = "Pro" }

    /** Debug builds only: pretends Pro is on sale so CI can photograph the locked app. */
    fun previewLocked(allTried: Boolean) {
        preview = true; forSale = true; playPlan = null; accountPro = false; monthlyPrice = "$4.99"; lifetimePrice = "$49.99"
        tried = if (allTried) ProFeature.entries.map { it.name }.toSet() else emptySet()
    }

    // ---- Google Play

    /** On start and each time the app comes back: prices, purchases and the account's Pro. */
    fun refresh() {
        if (preview) return
        val c = client ?: BillingClient.newBuilder(app)
            .setListener { r, purchases -> scope.launch { bought(r, purchases) } }
            .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
            .enableAutoServiceReconnection()
            .build().also { client = it }
        if (c.isReady) { load(c); return }
        if (c.connectionState == BillingClient.ConnectionState.CONNECTING) return
        c.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(r: BillingResult) {
                scope.launch { if (r.responseCode == BillingResponseCode.OK) load(c) else syncAccount() }
            }
            override fun onBillingServiceDisconnected() {}
        })
    }

    private fun load(c: BillingClient) {
        queryProducts(c, MONTHLY, ProductType.SUBS)
        queryProducts(c, LIFETIME, ProductType.INAPP)
        queryPurchases(c, null)
    }

    private fun queryProducts(c: BillingClient, id: String, type: String) {
        val product = QueryProductDetailsParams.Product.newBuilder().setProductId(id).setProductType(type).build()
        c.queryProductDetailsAsync(QueryProductDetailsParams.newBuilder().setProductList(listOf(product)).build()) { r, result ->
            val d = result.productDetailsList.firstOrNull()
            if (r.responseCode == BillingResponseCode.OK && d != null) scope.launch {
                details = details + (id to d)
                if (id == MONTHLY) monthlyPrice = basePlan(d)?.pricingPhases?.pricingPhaseList?.lastOrNull()?.formattedPrice
                else lifetimePrice = d.oneTimePurchaseOfferDetails?.formattedPrice
                if (monthlyPrice != null || lifetimePrice != null) { forSale = true; prefs.edit().putBoolean("for_sale", true).apply() }
            }
        }
    }

    /** The plain monthly plan, not a promotional offer. */
    private fun basePlan(d: ProductDetails) = d.subscriptionOfferDetails?.let { all -> all.firstOrNull { it.offerId == null } ?: all.firstOrNull() }

    private fun queryPurchases(c: BillingClient, done: ((Boolean) -> Unit)?) {
        fun params(type: String) = QueryPurchasesParams.newBuilder().setProductType(type).build()
        c.queryPurchasesAsync(params(ProductType.INAPP)) { r1, once ->
            c.queryPurchasesAsync(params(ProductType.SUBS)) { r2, subs ->
                scope.launch {
                    // Only a full answer may take Pro away; offline keeps what was there.
                    if (r1.responseCode != BillingResponseCode.OK || r2.responseCode != BillingResponseCode.OK) { done?.invoke(false); return@launch }
                    own(once + subs)
                    done?.invoke(true)
                }
            }
        }
    }

    private suspend fun bought(r: BillingResult, purchases: List<Purchase>?) {
        when (r.responseCode) {
            BillingResponseCode.OK -> {
                val all = purchases.orEmpty()
                if (all.any { it.purchaseState == Purchase.PurchaseState.PENDING }) note = Note.Pending
                if (all.any { it.purchaseState == Purchase.PurchaseState.PURCHASED }) { note = null; client?.let { queryPurchases(it, null) } }
            }
            BillingResponseCode.USER_CANCELED -> note = null
            BillingResponseCode.ITEM_ALREADY_OWNED -> client?.let { queryPurchases(it, null) }
            else -> note = Note.Failed
        }
    }

    private suspend fun own(purchases: List<Purchase>) {
        val paid = purchases.filter { it.purchaseState == Purchase.PurchaseState.PURCHASED && it.purchaseToken != prefs.getString("refused", null) }
        val best = paid.firstOrNull { LIFETIME in it.products } ?: paid.firstOrNull { MONTHLY in it.products }
        setPlan(best?.let { if (LIFETIME in it.products) LIFETIME else MONTHLY })
        // Google refunds a purchase that isn't acknowledged within three days.
        paid.filter { !it.isAcknowledged }.forEach { p ->
            client?.acknowledgePurchase(AcknowledgePurchaseParams.newBuilder().setPurchaseToken(p.purchaseToken).build()) { }
        }
        if (best != null) check(best)
        syncAccount()
    }

    private fun setPlan(plan: String?) {
        playPlan = plan
        prefs.edit().putString("play_plan", plan).apply()
    }

    /** Opens Google Play's payment sheet. The answer arrives in [bought]. */
    fun buy(activity: Activity, id: String) {
        note = null
        val d = details[id] ?: run { note = Note.Failed; return }
        val item = BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(d)
        if (id == MONTHLY) item.setOfferToken(basePlan(d)?.offerToken ?: run { note = Note.Failed; return })
        val flow = BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(item.build()))
        AccountRepository.get(app).session.value?.let { flow.setObfuscatedAccountId(accountHash(it.userId)) }
        val r = client?.launchBillingFlow(activity, flow.build())
        if (r?.responseCode != BillingResponseCode.OK && r?.responseCode != BillingResponseCode.ITEM_ALREADY_OWNED) note = Note.Failed
    }

    fun restore() {
        note = null
        val c = client?.takeIf { it.isReady } ?: run { note = Note.Failed; refresh(); return }
        queryPurchases(c) { ok -> note = if (!ok) Note.Failed else if (active) Note.Restored else Note.NothingToRestore }
    }

    // ---- PhoneFuturist account

    private fun accountHash(userId: String) =
        MessageDigest.getInstance("SHA-256").digest("pro-account:$userId".toByteArray()).joinToString("") { "%02x".format(it) }

    /** Has our server confirm the purchase with Google, which also saves it to the signed-in account. */
    private suspend fun check(p: Purchase) {
        val user = AccountRepository.get(app).session.value?.userId
        val key = p.purchaseToken.hashCode().toString() + ":" + (user ?: "")
        if (prefs.getString("checked", null) == key && System.currentTimeMillis() - prefs.getLong("checked_at", 0) < 86_400_000) return
        val product = if (LIFETIME in p.products) LIFETIME else MONTHLY
        val (code, o) = call("POST", JSONObject().put("productId", product).put("purchaseToken", p.purchaseToken))
        if (code != 200) return  // our server or Google can't answer: trust Play on the phone
        syncedFor = null  // the account may have just gained Pro
        if (o.optBoolean("valid", true)) prefs.edit().putString("checked", key).putLong("checked_at", System.currentTimeMillis()).apply()
        else { prefs.edit().putString("refused", p.purchaseToken).apply(); setPlan(null) }
    }

    /** Reads Pro from the account. Kept for a week so it works offline. */
    suspend fun syncAccount() {
        if (preview) return
        if (AccountRepository.get(app).session.value == null) { syncedFor = null; setAccount(0); return }
        val user = AccountRepository.get(app).session.value?.userId
        // Coming back to the app shouldn't ask every time.
        if (user == syncedFor && android.os.SystemClock.elapsedRealtime() - syncedAt < 600_000) return
        val (code, o) = call("GET", null)
        if (code != 200) return
        syncedFor = user; syncedAt = android.os.SystemClock.elapsedRealtime()
        val week = System.currentTimeMillis() + 7 * 86_400_000L
        val ends = if (o.isNull("expiresAt")) week else runCatching { Instant.parse(o.getString("expiresAt")).toEpochMilli() }.getOrDefault(week)
        setAccount(if (o.optBoolean("pro")) minOf(week, ends) else 0)
    }

    private fun setAccount(until: Long) {
        accountPro = until > System.currentTimeMillis()
        prefs.edit().putLong("account_until", until).apply()
    }

    private suspend fun call(method: String, body: JSONObject?): Pair<Int, JSONObject> {
        val token = AccountRepository.get(app).accessToken()
        return withContext(Dispatchers.IO) {
            runCatching {
                val conn = (URL("$SITE/api/app/pro").openConnection() as HttpURLConnection).apply {
                    requestMethod = method; connectTimeout = 15_000; readTimeout = 20_000
                    token?.let { setRequestProperty("authorization", "Bearer $it") }
                    if (body != null) { setRequestProperty("content-type", "application/json"); doOutput = true }
                }
                if (body != null) conn.outputStream.use { it.write(body.toString().toByteArray()) }
                val code = conn.responseCode
                val text = (if (code < 400) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() } ?: "{}"
                conn.disconnect()
                code to runCatching { JSONObject(text) }.getOrDefault(JSONObject())
            }.getOrDefault(0 to JSONObject())
        }
    }
}

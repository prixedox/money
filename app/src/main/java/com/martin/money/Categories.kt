package com.martin.money

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import java.text.Normalizer

/** A top-level category of the app's scheme: fixed icon and color, so it looks the same every month. */
data class SchemeCategory(val type: TxnType, val name: String, val icon: ImageVector, val color: Color, val subs: List<String> = emptyList())

// Built from 5.5 years of Martin's Money Manager history (2026-11-24): split where spending is large or recurring
// (rent, subscriptions, gym, fuel, lunches), merged where it was a handful of rows (Culture, Furniture, Games).
val SCHEME: List<SchemeCategory> = listOf(
    SchemeCategory(TxnType.EXPENSE, "Food", Icons.Default.Restaurant, Color(0xFFF7944D), listOf("Groceries", "Lunch", "Eating out")),
    SchemeCategory(TxnType.EXPENSE, "Housing", Icons.Default.Home, Color(0xFF3A7BD5), listOf("Rent", "Internet", "Utilities & insurance")),
    SchemeCategory(TxnType.EXPENSE, "Subscriptions", Icons.Default.Subscriptions, Color(0xFF8E6CD8)),
    SchemeCategory(TxnType.EXPENSE, "Transport", Icons.Default.DirectionsCar, Color(0xFF3FB8AF), listOf("Fuel", "Car", "Public transport", "Taxi")),
    SchemeCategory(TxnType.EXPENSE, "Unhealthy", Icons.Default.SmokingRooms, Color(0xFF8D6E63), listOf("Nicotine", "Alcohol", "Energy drinks", "Junk food")),
    SchemeCategory(TxnType.EXPENSE, "Social & Fun", Icons.Default.Celebration, Color(0xFFD86CB5), listOf("Events & tickets", "Hanging out", "Coffee")),
    SchemeCategory(TxnType.EXPENSE, "Sport", Icons.Default.FitnessCenter, Color(0xFF7BC67B), listOf("Gym & martial arts", "Gear")),
    SchemeCategory(TxnType.EXPENSE, "Health", Icons.Default.LocalHospital, Color(0xFF2E9E5B), listOf("Dentist", "Medicine", "Supplements")),
    SchemeCategory(TxnType.EXPENSE, "Tech", Icons.Default.Devices, Color(0xFF546E7A)),
    SchemeCategory(TxnType.EXPENSE, "Home", Icons.Default.Chair, Color(0xFFBCAAA4)),
    SchemeCategory(TxnType.EXPENSE, "Clothes", Icons.Default.Checkroom, Color(0xFFF5C542)),
    SchemeCategory(TxnType.EXPENSE, "Personal care", Icons.Default.ContentCut, Color(0xFFE57373), listOf("Haircut")),
    SchemeCategory(TxnType.EXPENSE, "Gifts", Icons.Default.CardGiftcard, Color(0xFFF2545B), listOf("Eli", "Family", "Friends")),
    SchemeCategory(TxnType.EXPENSE, "Travel", Icons.Default.Flight, Color(0xFF00ACC1), listOf("Transport", "Accommodation", "Food", "Activities")),
    SchemeCategory(TxnType.EXPENSE, "Lent money", Icons.Default.Handshake, Color(0xFF9575CD)),
    SchemeCategory(TxnType.EXPENSE, "Education", Icons.Default.School, Color(0xFF5C6BC0)),
    SchemeCategory(TxnType.EXPENSE, "Fees & fines", Icons.Default.Gavel, Color(0xFF9E9E9E)),
    SchemeCategory(TxnType.EXPENSE, "Other", Icons.Default.Sell, Color(0xFF78909C)),
    SchemeCategory(TxnType.INCOME, "Salary", Icons.Default.Payments, Color(0xFF2E9E5B)),
    SchemeCategory(TxnType.INCOME, "Bonus", Icons.Default.EmojiEvents, Color(0xFFF5C542)),
    SchemeCategory(TxnType.INCOME, "Taxi", Icons.Default.LocalTaxi, Color(0xFFF7944D)),
    SchemeCategory(TxnType.INCOME, "Petty cash", Icons.Default.AccountBalanceWallet, Color(0xFF3FB8AF)),
    SchemeCategory(TxnType.INCOME, "Return", Icons.Default.Replay, Color(0xFF8E6CD8)),
    SchemeCategory(TxnType.INCOME, "Other", Icons.Default.Sell, Color(0xFF78909C)),
)

private val schemeByKey = SCHEME.associateBy { it.type to it.name }

/** Icon and color of a top-level category: the scheme's, or a stable pick from the name for categories added later. */
fun categoryStyle(root: Category?): Pair<ImageVector, Color> {
    if (root == null) return Icons.Default.SwapHoriz to Muted
    schemeByKey[root.type to root.name]?.let { return it.icon to it.color }
    return categoryIcon(root.name) to Palette[Math.floorMod(root.name.lowercase().hashCode(), 8)]
}

private fun ascii(s: String?): String =
    Normalizer.normalize(s.orEmpty(), Normalizer.Form.NFD).replace(Regex("\\p{M}"), "").lowercase().trim()

private fun String.has(vararg words: String) = words.any { it in this }

/** Old Money Manager names plus the scheme's own, so a second run is a no-op and user-made categories stay as they are. */
private val OLD_EXPENSE = setOf("apparel", "beauty", "borrow", "culture", "education", "food", "gift", "health", "household",
    "other", "social life", "transportation", "travelling", "unhealthy")

/**
 * The scheme category ("Name" to optional "Sub") for an expense in old category [cat] / [sub] with [note],
 * or null to leave it alone. Note keywords win over the old category, because the old subcategories were mostly empty.
 */
fun recategorizeExpense(cat: String, sub: String?, note: String): Pair<String, String?>? {
    val c = ascii(cat)
    val s = ascii(sub)
    val n = ascii(note)
    val scheme = schemeByKey[TxnType.EXPENSE to cat]
    if (c !in OLD_EXPENSE && scheme == null) return null

    // Whole trips and gifts stay together, whatever was bought.
    if (c == "travelling" || c == "travel") return "Travel" to when {
        s == "accomodation" || n.has("ubytko", "ubytovani", "kemp") -> "Accommodation"
        s == "travel" || s == "transport" || n.has("letenk", "vlak", "cest", "jizd", "plyn", "dalnic", "parkovani", "tunel", "mhd") -> "Transport"
        s == "food" || n.has("jidlo", "kava", "obed") -> "Food"
        s == "entrances" || s == "activities" || n.has("vstup", "museum", "tivoli", "koloseum") -> "Activities"
        sub != null && sub in SCHEME_SUBS.getValue("Travel") -> sub
        else -> null
    }
    if (c == "gift" || c == "gifts") return "Gifts" to when {
        n.has("eli") -> "Eli"
        n.has("mamk", "mamc", "tat", "segr", "babi", "rodic", "den matek", "matk") -> "Family"
        n.has("ondr", "matej", "kacc", "stepan", "ados", "popi") -> "Friends"
        sub != null && sub in SCHEME_SUBS.getValue("Gifts") -> sub
        else -> null
    }
    if (c == "borrow" || c == "lent money") return "Lent money" to null

    return when {
        n.has("velo", "vap", "elfa", "doutnik", "ciga") -> "Unhealthy" to "Nicotine"
        n.has("energylandia") -> "Social & Fun" to "Events & tickets"
        n.has("energet", "energy", "energia", "monster", "monstr", "tiger", "shock", "semtex", "redbull", "crazy wolf", "kong",
            "kofkain", "juiced", "konster") || n == "cw" -> "Unhealthy" to "Energy drinks"
        n.has("nealko", "birell") -> "Social & Fun" to "Hanging out"
        n.has("pivo", "pivk", "chlast", "alko", "vino", "borovic", "punc", "siml", "burcak", "rum", "bivo", "flasky na clash") ->
            "Unhealthy" to "Alcohol"
        n.has("youtube", "netflix", "spotify", "claude", "vscode", "chatgpt") -> "Subscriptions" to null
        n.has("najem", "bydleni") -> "Housing" to "Rent"
        n.has("internet") || n.startsWith("net ") || n == "net" -> "Housing" to "Internet"
        n.has("odpad", "pojistka", "cistirn") -> "Housing" to "Utilities & insurance"
        n.has("pojisteni karty", "poplatek", "pokuta", "expirace", "korekce") -> "Fees & fines" to null
        n.has("plomba", "dental", "zub") -> "Health" to "Dentist"
        n.has("gymbeam", "protein", "kreatin", "magnes", "vitamin", "ashwa", "multivit", "draslik") -> "Health" to "Supplements"
        n.has("draculino", "mma", "fitko", "posilk", "elements gym", "atlas", "fitclub", "trenink") -> "Sport" to "Gym & martial arts"
        n.has("jitsu", "kimono") -> "Sport" to "Gear"
        n.has("strih") -> "Personal care" to "Haircut"
        n.has("plyn", "benzin", "tankov", "nafta") -> "Transport" to "Fuel"
        n.has("dalnic", "parkov", "parking", "oprava auta") -> "Transport" to "Car"
        n.has("tago", "taxi", "bolt", "uber") -> "Transport" to "Taxi"
        (c == "transportation" || c == "transport") && n.has("bus", "mhd", "tramvaj", "metro", "vlak", "jizdenk", "preklik", "ova") ->
            "Transport" to "Public transport"
        n.has("grafik", "notebook", "komponent", "klavesnic", "mys", "mobil", "sluchat", "router", "adapter", "nabijeck", "kabel",
            "carplay", "monitor", "set k pc") -> "Tech" to null
        n.has("ikea", "ikei", "vysavac", "nabyt", "deska", "zidle", "bednick", "vonavk") -> "Home" to null
        n.has("boty", "rifle", "trick", "mikin", "bunda", "kroks", "ponozk", "obleku", "motyl") -> "Clothes" to null
        n.has("kindl", "kniha") -> "Education" to null
        n.has("na kartu na jidlo", "lidl", "tesco", "albert", "kaufland", "billa", "penny", "banan", "rohlik") -> "Food" to "Groceries"
        n.has("obed", "jidlo v praci") -> "Food" to "Lunch"
        n.has("kebab", "kebis", "pizza", "pixza", "kfc", "donald", "mekac", "burger", "bageta", "gulas", "capolitos", "imrvere") ->
            "Food" to "Eating out"
        n.has("kava", "matcha", "kafe") -> "Social & Fun" to "Coffee"
        n.has("clash", "kino", "majales", "beatsy", "csgo", "listek", "vstup", "zoo", "aquapark", "minigolf", "dimension", "kviz",
            "rozlucka", "hrad") -> "Social & Fun" to "Events & tickets"
        // Food and Unhealthy exist in both schemes; their old lowercase subcategories still need renaming.
        scheme != null && (sub == null || sub in scheme.subs) -> cat to sub
        else -> byOldCategory(c, s)
    }
}

private val SCHEME_SUBS: Map<String, List<String>> = SCHEME.filter { it.type == TxnType.EXPENSE }.associate { it.name to it.subs }

private fun byOldCategory(c: String, s: String): Pair<String, String?> = when (c) {
    "food" -> "Food" to when (s) { "groceries" -> "Groceries"; "eating out" -> "Eating out"; else -> null }
    "apparel" -> "Clothes" to null
    "beauty" -> "Personal care" to if (s == "hair") "Haircut" else null
    "culture" -> "Social & Fun" to "Events & tickets"
    "education" -> "Education" to null
    "health" -> when (s) {
        "exercise" -> "Sport" to "Gym & martial arts"
        "medicine" -> "Health" to "Medicine"
        "supplements" -> "Health" to "Supplements"
        else -> "Health" to null
    }
    "household" -> when (s) {
        "services" -> "Housing" to null
        "rent" -> "Housing" to "Rent"
        "subscribtions" -> "Subscriptions" to null
        else -> "Home" to null
    }
    "social life" -> "Social & Fun" to when (s) { "coffee" -> "Coffee"; "entrance" -> "Events & tickets"; else -> "Hanging out" }
    "transportation" -> "Transport" to when (s) { "car" -> "Car"; "mhd" -> "Public transport"; "taxi" -> "Taxi"; else -> null }
    "unhealthy" -> "Unhealthy" to when (s) {
        "junk" -> "Junk food"; "alcohol" -> "Alcohol"; "nicotine" -> "Nicotine"; "energy drinks" -> "Energy drinks"; else -> null
    }
    else -> "Other" to null
}

/**
 * Moves every expense into the scheme and returns the complete new category table plus the transactions that changed.
 * Scheme categories always exist (so they can be picked for new entries); other categories survive only while used.
 */
fun reorganizeCategories(categories: List<Category>, txns: List<Txn>): Pair<List<Category>, List<Txn>> {
    val byId = categories.associateBy { it.id }
    var nextId = (categories.maxOfOrNull { it.id } ?: 0L) + 1
    val result = categories.toMutableList()
    fun find(type: TxnType, name: String, parentId: Long?) = result.firstOrNull { it.type == type && it.name == name && it.parentId == parentId }
    fun ensure(type: TxnType, name: String, parentId: Long?): Category =
        find(type, name, parentId) ?: Category(nextId++, type, name, parentId).also { result += it }

    for (s in SCHEME) {
        val root = ensure(s.type, s.name, null)
        s.subs.forEach { ensure(s.type, it, root.id) }
    }
    val changed = txns.mapNotNull { t ->
        if (t.type != TxnType.EXPENSE) return@mapNotNull null
        val c = t.categoryId?.let { byId[it] } ?: return@mapNotNull null
        val root = c.parentId?.let { byId[it] } ?: c
        val (name, sub) = recategorizeExpense(root.name, if (c.parentId != null) c.name else null, t.note) ?: return@mapNotNull null
        val newRoot = ensure(TxnType.EXPENSE, name, null)
        val target = sub?.let { ensure(TxnType.EXPENSE, it, newRoot.id) } ?: newRoot
        if (target.id == t.categoryId) null else t.copy(categoryId = target.id)
    }
    val finalIds = txns.associate { it.id to it.categoryId } + changed.associate { it.id to it.categoryId }
    val used = finalIds.values.filterNotNull().toSet()
    val schemeRoots = SCHEME.map { it.type to it.name }.toSet()
    val schemeSubs = SCHEME.flatMap { r -> r.subs.map { Triple(r.type, r.name, it) } }.toSet()
    val rootById = result.filter { it.parentId == null }.associateBy { it.id }
    val keptRoots = rootById.values.filter { r ->
        (r.type to r.name) in schemeRoots || r.id in used || result.any { it.parentId == r.id && it.id in used }
    }.map { it.id }.toSet()
    val kept = result.filter { c ->
        val parent = c.parentId?.let { rootById[it] }
        if (c.parentId == null) c.id in keptRoots
        else parent != null && parent.id in keptRoots && (c.id in used || Triple(c.type, parent.name, c.name) in schemeSubs)
    }
    return kept to changed
}

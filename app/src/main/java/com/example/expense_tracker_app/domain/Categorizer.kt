package com.example.expense_tracker_app.domain

/** Built-in names first, then clue words. The user's own past choice is checked before this, in the repository. */
object Categorizer {
    private fun words(vararg w: String) = w.toList()

    private val names = mapOf(
        "Food" to words("swiggy", "zomato", "dominos", "domino's", "mcdonald", "kfc", "burger king", "starbucks", "pizza hut", "subway", "eatclub", "faasos", "haldiram", "chaayos", "eatsure"),
        "Groceries" to words("bigbasket", "blinkit", "zepto", "instamart", "dmart", "d mart", "avenue supermarts", "jiomart", "reliance fresh", "reliance smart", "licious", "country delight"),
        "Travel" to words("uber", "ola", "olacabs", "rapido", "irctc", "redbus", "makemytrip", "goibibo", "indigo", "ixigo", "fastag", "namma yatri", "air india", "cleartrip", "metro rail", "indian oil", "hpcl", "bpcl"),
        "Bills" to words("airtel", "jio", "vodafone", "vi prepaid", "bescom", "tata power", "msedcl", "mahavitaran", "adani electricity", "act fibernet", "bsnl", "tata play", "bharat gas", "indane"),
        "Shopping" to words("amazon", "flipkart", "myntra", "ajio", "nykaa", "meesho", "croma", "reliance digital", "decathlon", "ikea", "lenskart", "zudio", "westside", "pantaloons", "h&m"),
        "Health" to words("apollo", "pharmeasy", "netmeds", "1mg", "practo", "medplus", "cult.fit", "curefit", "wellness forever"),
        "Fun" to words("netflix", "hotstar", "spotify", "bookmyshow", "pvr", "inox", "sonyliv", "youtube", "steam", "prime video"),
        "Education" to words("udemy", "coursera", "unacademy", "byju", "physics wallah"),
        "Home" to words("urban company", "urbanclap", "nobroker", "pepperfry"),
    )
    private val clues = mapOf(
        "Health" to words("medical", "medico", "pharmacy", "pharma", "chemist", "hospital", "clinic", "diagnostic", "dental", "doctor"),
        "Travel" to words("petrol", "petroleum", "fuel", "filling station", "parking", "travels", "taxi", "cab", "toll", "railway", "metro"),
        "Groceries" to words("kirana", "grocery", "groceries", "supermarket", "super market", "mart", "dairy", "vegetable", "fruits", "provision", "milk"),
        "Food" to words("restaurant", "cafe", "hotel", "bakery", "sweets", "biryani", "dhaba", "chai", "tea", "coffee", "kitchen", "foods", "juice", "canteen", "mess", "bhojanalaya", "caterers"),
        "Bills" to words("electricity", "recharge", "broadband", "gas agency", "water board", "insurance", "postpaid", "prepaid"),
        "Education" to words("school", "college", "university", "tuition", "books", "book depot", "academy"),
        "Shopping" to words("fashion", "garments", "textiles", "footwear", "electronics", "jewellers", "stores", "store", "mall", "boutique"),
        "Fun" to words("cinema", "theatre", "gaming", "multiplex"),
        "Home" to words("hardware", "furniture", "laundry", "salon", "plumber", "rent"),
    )

    fun guess(payee: String): String? = match(names, payee) ?: match(clues, payee)

    private fun match(table: Map<String, List<String>>, payee: String): String? {
        val text = " " + payee.lowercase().replace(Regex("[^a-z0-9&'.]+"), " ") + " "
        return table.entries.firstOrNull { (_, list) -> list.any { " $it " in text || (it.length >= 6 && it in text) } }?.key
    }
}

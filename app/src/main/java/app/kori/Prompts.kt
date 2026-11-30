package app.kori

/**
 * Sentences the Owner reads aloud in the Voice Lab. [ref] is what was meant, used to
 * score each speech engine. [lang] is the language Android's recognizer is told to expect.
 */
data class Prompt(val id: String, val ref: String, val lang: String)

val PROMPTS = listOf(
    Prompt("01", "রাফিকে ৫০০ টাকা দিলাম", "bn-BD"),
    Prompt("02", "আজকে বাজারে চাল ২০০, তেল ১৮০", "bn-BD"),
    Prompt("03", "বাসা থেকে ভার্সিটি রিকশা ভাড়া ৪০ টাকা", "bn-BD"),
    Prompt("04", "আম্মু বিকাশে ৩০০০ টাকা পাঠাইছে", "bn-BD"),
    Prompt("05", "তানভীর আমাকে ২০০০ টাকা ধার দিছে, পরের মাসে ফেরত দিব", "bn-BD"),
    Prompt("06", "সিএনজি ভাড়া দেড়শো টাকা", "bn-BD"),
    Prompt("07", "সাড়ে তিনশো টাকার ওষুধ কিনলাম", "bn-BD"),
    Prompt("08", "গতকাল ফুডপান্ডা থেকে বার্গার অর্ডার করছি ৪৫০ টাকা", "bn-BD"),
    Prompt("09", "রাফির ২০০ টাকা মাফ করে দিলাম", "bn-BD"),
    Prompt("10", "টিউশনি থেকে ৫০০০ টাকা পাইলাম", "bn-BD"),
    Prompt("11", "ওই রিকশার টা ৪০ না, ৬০ ছিল", "bn-BD"),
    Prompt("12", "এই সপ্তাহে কত খরচ হইছে?", "bn-BD"),
    Prompt("13", "আজকে lunch এ ২৫০ টাকা খরচ হইছে", "bn-BD"),
    Prompt("14", "bKash এ মোবাইল রিচার্জ ১০০", "bn-BD"),
    Prompt("15", "Mehedi bhai ke 1200 taka return dilam", "bn-BD"),
    Prompt("16", "Spent 80 taka on rickshaw to university yesterday", "en-US"),
    Prompt("17", "Rafi paid me back 300", "en-US"),
    Prompt("18", "Dinner 600 with Rafi and Tanvir, split three ways", "en-US"),
    Prompt("19", "How much did I spend on transport this month?", "en-US"),
    Prompt("20", "Delete the last one", "en-US"),
    // Free rows: say anything natural, then type what you meant.
    Prompt("21", "", "bn-BD"),
    Prompt("22", "", "bn-BD"),
    Prompt("23", "", "bn-BD"),
    Prompt("24", "", "en-US"),
    Prompt("25", "", "en-US"),
)

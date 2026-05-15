package com.aksharadeep.tutor

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class Subject(val subjectId: String, val name: String, val iconName: String, val colorHex: String)
data class Chapter(val chapterId: Int, val subjectId: String, val chapterNumber: Int, val chapterName: String, val status: String)
data class Question(
    val questionId: Int,
    val chapterId: Int,
    val questionText: String,
    val optionA: String,
    val optionB: String,
    val optionC: String,
    val optionD: String,
    val correctOption: String,
    val explanation: String
)
data class Score(
    val scoreId: Int,
    val chapterId: Int,
    val subjectId: String,
    val scorePercent: Float,
    val correctAnswers: Int,
    val totalQuestions: Int,
    val timeTakenSeconds: Int,
    val timestamp: Long
)

class StudyDatabase(context: Context) : SQLiteOpenHelper(context, "akshara_deepa.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE subjects(subjectId TEXT PRIMARY KEY, name TEXT NOT NULL, iconName TEXT NOT NULL, colorHex TEXT NOT NULL)")
        db.execSQL("CREATE TABLE chapters(chapterId INTEGER PRIMARY KEY AUTOINCREMENT, subjectId TEXT NOT NULL, chapterNumber INTEGER NOT NULL, chapterName TEXT NOT NULL, status TEXT NOT NULL DEFAULT 'NOT_STARTED')")
        db.execSQL("CREATE TABLE questions(questionId INTEGER PRIMARY KEY AUTOINCREMENT, chapterId INTEGER NOT NULL, questionText TEXT NOT NULL, optionA TEXT NOT NULL, optionB TEXT NOT NULL, optionC TEXT NOT NULL, optionD TEXT NOT NULL, correctOption TEXT NOT NULL, explanation TEXT NOT NULL)")
        db.execSQL("CREATE TABLE scores(scoreId INTEGER PRIMARY KEY AUTOINCREMENT, chapterId INTEGER NOT NULL, subjectId TEXT NOT NULL, scorePercent REAL NOT NULL, correctAnswers INTEGER NOT NULL, totalQuestions INTEGER NOT NULL, timeTakenSeconds INTEGER NOT NULL, timestamp INTEGER NOT NULL)")
        seed(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun subjects(): List<Subject> = readableDatabase.rawQuery("SELECT * FROM subjects ORDER BY subjectId", null).use { c ->
        buildList { while (c.moveToNext()) add(Subject(c.s("subjectId"), c.s("name"), c.s("iconName"), c.s("colorHex"))) }
    }

    fun subject(id: String): Subject? = readableDatabase.rawQuery("SELECT * FROM subjects WHERE subjectId=?", arrayOf(id)).use { c ->
        if (c.moveToFirst()) Subject(c.s("subjectId"), c.s("name"), c.s("iconName"), c.s("colorHex")) else null
    }

    fun chapters(subjectId: String): List<Chapter> = readableDatabase.rawQuery(
        "SELECT * FROM chapters WHERE subjectId=? ORDER BY chapterNumber",
        arrayOf(subjectId)
    ).use { c -> buildList { while (c.moveToNext()) add(c.chapter()) } }

    fun allChapters(): List<Chapter> = readableDatabase.rawQuery("SELECT * FROM chapters ORDER BY subjectId, chapterNumber", null).use { c ->
        buildList { while (c.moveToNext()) add(c.chapter()) }
    }

    fun chapter(id: Int): Chapter? = readableDatabase.rawQuery("SELECT * FROM chapters WHERE chapterId=?", arrayOf(id.toString())).use { c ->
        if (c.moveToFirst()) c.chapter() else null
    }

    fun updateChapterStatus(chapterId: Int, status: String) {
        writableDatabase.update("chapters", ContentValues().apply { put("status", status) }, "chapterId=?", arrayOf(chapterId.toString()))
    }

    fun questions(chapterId: Int, limit: Int = 5): List<Question> = readableDatabase.rawQuery(
        "SELECT * FROM questions WHERE chapterId=? ORDER BY random() LIMIT ?",
        arrayOf(chapterId.toString(), limit.toString())
    ).use { c -> buildList { while (c.moveToNext()) add(c.question()) } }

    fun questionsByIds(ids: List<Int>): List<Question> {
        if (ids.isEmpty()) return emptyList()
        val placeholders = ids.joinToString(",") { "?" }
        return readableDatabase.rawQuery("SELECT * FROM questions WHERE questionId IN ($placeholders)", ids.map { it.toString() }.toTypedArray()).use { c ->
            val byId = mutableMapOf<Int, Question>()
            while (c.moveToNext()) c.question().also { byId[it.questionId] = it }
            ids.mapNotNull { byId[it] }
        }
    }

    fun insertScore(score: Score) {
        writableDatabase.insert("scores", null, ContentValues().apply {
            put("chapterId", score.chapterId)
            put("subjectId", score.subjectId)
            put("scorePercent", score.scorePercent)
            put("correctAnswers", score.correctAnswers)
            put("totalQuestions", score.totalQuestions)
            put("timeTakenSeconds", score.timeTakenSeconds)
            put("timestamp", score.timestamp)
        })
    }

    fun latestScore(chapterId: Int): Score? = readableDatabase.rawQuery(
        "SELECT * FROM scores WHERE chapterId=? ORDER BY timestamp DESC LIMIT 1",
        arrayOf(chapterId.toString())
    ).use { c -> if (c.moveToFirst()) c.score() else null }

    fun averageScore(subjectId: String): Float = readableDatabase.rawQuery(
        "SELECT AVG(scorePercent) AS avgScore FROM scores WHERE subjectId=?",
        arrayOf(subjectId)
    ).use { c -> if (c.moveToFirst() && !c.isNull(0)) c.getFloat(0) else 0f }

    fun allScores(): List<Score> = readableDatabase.rawQuery("SELECT * FROM scores ORDER BY timestamp DESC", null).use { c ->
        buildList { while (c.moveToNext()) add(c.score()) }
    }

    fun masteredCount(subjectId: String): Int = count("SELECT COUNT(*) FROM chapters WHERE subjectId=? AND status='MASTERED'", subjectId)
    fun totalCount(subjectId: String): Int = count("SELECT COUNT(*) FROM chapters WHERE subjectId=?", subjectId)

    fun progressVelocity(subjectId: String): Float {
        val total = totalCount(subjectId)
        return if (total == 0) 0f else masteredCount(subjectId) * 100f / total
    }

    fun studyStreakDays(): Int {
        val formatter = SimpleDateFormat("yyyyMMdd", Locale.US)
        val days = allScores().map { formatter.format(Date(it.timestamp)) }.toSet()
        var streak = 0
        val cursor = Calendar.getInstance()
        while (days.contains(formatter.format(cursor.time))) {
            streak++
            cursor.add(Calendar.DAY_OF_YEAR, -1)
        }
        return streak
    }

    fun dailyGoalChapter(subjectId: String): Chapter? = chapters(subjectId).sortedBy {
        when (it.status) {
            "IN_PROGRESS" -> 1
            "NOT_STARTED" -> 2
            "MASTERED" -> 3
            else -> 4
        }
    }.firstOrNull()

    private fun count(sql: String, subjectId: String): Int = readableDatabase.rawQuery(sql, arrayOf(subjectId)).use { c ->
        if (c.moveToFirst()) c.getInt(0) else 0
    }

    private fun Cursor.chapter() = Chapter(i("chapterId"), s("subjectId"), i("chapterNumber"), s("chapterName"), s("status"))
    private fun Cursor.question() = Question(i("questionId"), i("chapterId"), s("questionText"), s("optionA"), s("optionB"), s("optionC"), s("optionD"), s("correctOption"), s("explanation"))
    private fun Cursor.score() = Score(i("scoreId"), i("chapterId"), s("subjectId"), getFloat(getColumnIndexOrThrow("scorePercent")), i("correctAnswers"), i("totalQuestions"), i("timeTakenSeconds"), getLong(getColumnIndexOrThrow("timestamp")))
    private fun Cursor.s(name: String) = getString(getColumnIndexOrThrow(name))
    private fun Cursor.i(name: String) = getInt(getColumnIndexOrThrow(name))

    private fun seed(db: SQLiteDatabase) {
        listOf(
            Subject("MATH", "Mathematics", "ic_math", "#1565C0"),
            Subject("SCI", "Science", "ic_sci", "#2E7D32"),
            Subject("SOC", "Social Studies", "ic_soc", "#E65100")
        ).forEach { db.insert("subjects", null, ContentValues().apply { put("subjectId", it.subjectId); put("name", it.name); put("iconName", it.iconName); put("colorHex", it.colorHex) }) }

        val chapterMap = mutableMapOf<String, Int>()
        val chapters = mapOf(
            "MATH" to listOf("Real Numbers", "Polynomials", "Pair of Linear Equations", "Quadratic Equations", "Arithmetic Progressions", "Triangles", "Coordinate Geometry"),
            "SCI" to listOf("Chemical Reactions and Equations", "Acids, Bases and Salts", "Metals and Non-metals", "Life Processes", "Control and Coordination", "Electricity", "Our Environment"),
            "SOC" to listOf("Nationalism in India", "Resources and Development", "Agriculture", "Power Sharing", "Federalism", "Money and Credit")
        )
        chapters.forEach { (subjectId, names) ->
            names.forEachIndexed { index, name ->
                val id = db.insert("chapters", null, ContentValues().apply {
                    put("subjectId", subjectId)
                    put("chapterNumber", index + 1)
                    put("chapterName", name)
                    put("status", if (index == 0) "IN_PROGRESS" else "NOT_STARTED")
                }).toInt()
                chapterMap["$subjectId:$name"] = id
                seedQuestions(db, id, subjectId, name)
            }
        }
    }

    private fun seedQuestions(db: SQLiteDatabase, chapterId: Int, subjectId: String, chapterName: String) {
        val sample = when (chapterName) {
            "Real Numbers" -> listOf(
                q("Which of the following is an irrational number?", "sqrt(4)", "sqrt(9)", "sqrt(2)", "sqrt(16)", "C", "sqrt(2) cannot be written as p/q. Its decimal expansion does not terminate or repeat."),
                q("The HCF of 12 and 18 is:", "6", "3", "9", "36", "A", "12 = 2 x 2 x 3 and 18 = 2 x 3 x 3. The common highest factor is 6."),
                q("Which theorem says every composite number has a unique prime factorisation?", "Euclid's Division Lemma", "Fundamental Theorem of Arithmetic", "Factor Theorem", "Remainder Theorem", "B", "The Fundamental Theorem of Arithmetic gives unique prime factorisation. It applies to every integer greater than 1."),
                q("The decimal expansion of 17/8 is:", "Non-terminating", "Terminating", "Recurring", "Irrational", "B", "17 divided by 8 is 2.125. The denominator has only factor 2, so the decimal terminates."),
                q("LCM x HCF of two positive numbers equals:", "Their sum", "Their difference", "Their product", "Square of HCF", "C", "For two positive integers a and b, LCM(a,b) x HCF(a,b) = a x b. This helps solve number problems.")
            )
            "Chemical Reactions and Equations" -> listOf(
                q("What is a chemical equation?", "A symbolic representation of a chemical reaction", "A formula for an element", "A list of products only", "A word puzzle", "A", "A chemical equation uses symbols and formulas for reactants and products. It shows what changes during a reaction."),
                q("2H2 + O2 -> 2H2O is an example of:", "Decomposition", "Displacement", "Combination", "Double displacement", "C", "Hydrogen and oxygen combine to form water. Such reactions are called combination reactions."),
                q("A balanced chemical equation satisfies:", "Law of Conservation of Mass", "Boyle's Law", "Ohm's Law", "Newton's Law", "A", "Atoms are equal on both sides in a balanced equation. This supports conservation of mass."),
                q("In a decomposition reaction:", "Two substances form one product", "One substance breaks into simpler substances", "Atoms exchange places only", "No change occurs", "B", "Decomposition means breaking down. One compound forms two or more simpler products."),
                q("In an exothermic reaction:", "Heat is absorbed", "Surroundings become colder always", "Heat is released", "No energy changes", "C", "Exothermic reactions release heat to the surroundings. Burning is a common example.")
            )
            "Nationalism in India" -> listOf(
                q("The Non-Cooperation Movement was launched in:", "1915", "1920", "1930", "1942", "B", "Mahatma Gandhi launched it in 1920. It asked people to boycott British goods and institutions."),
                q("The Simon Commission was boycotted because:", "It had no economic plan", "It had no Indian members", "It supported partition", "It raised taxes", "B", "The commission had only British members. Indians protested with the slogan Simon Go Back."),
                q("The Dandi March was part of the:", "Non-Cooperation Movement", "Quit India Movement", "Civil Disobedience Movement", "Swadeshi Movement", "C", "Gandhi marched to Dandi in 1930 to break the salt law. This began Civil Disobedience."),
                q("Who said 'Swaraj is my birthright'?", "Mahatma Gandhi", "Jawaharlal Nehru", "Bal Gangadhar Tilak", "Bhagat Singh", "C", "Bal Gangadhar Tilak gave this famous call. It inspired people to demand self-rule."),
                q("Jallianwala Bagh massacre occurred in:", "Delhi", "Lahore", "Amritsar", "Bombay", "C", "It happened in Amritsar on April 13, 1919. The incident deeply angered Indians.")
            )
            else -> generatedQuestions(subjectId, chapterName)
        }
        sample.forEach {
            db.insert("questions", null, ContentValues().apply {
                put("chapterId", chapterId)
                put("questionText", it.questionText)
                put("optionA", it.optionA)
                put("optionB", it.optionB)
                put("optionC", it.optionC)
                put("optionD", it.optionD)
                put("correctOption", it.correctOption)
                put("explanation", it.explanation)
            })
        }
    }

    private fun generatedQuestions(subjectId: String, chapterName: String): List<Question> {
        val subject = when (subjectId) { "MATH" -> "Mathematics"; "SCI" -> "Science"; else -> "Social Studies" }
        return listOf(
            q("In $chapterName, what should you understand first?", "Definitions and key ideas", "Only page numbers", "Only drawings", "Only hard words", "A", "Strong basics make the chapter easier. Definitions help you solve questions correctly."),
            q("Which habit helps you revise $chapterName well?", "Skip examples", "Practice short questions daily", "Read once only", "Avoid notes", "B", "Daily practice improves memory. Short questions show whether you understood the topic."),
            q("A good way to answer a $subject question is to:", "Guess without reading", "Read the question carefully", "Choose the longest option", "Leave it blank", "B", "Careful reading prevents simple mistakes. Many questions can be solved by finding key words."),
            q("Why are examples important in $chapterName?", "They waste time", "They connect ideas to real problems", "They replace learning", "They are always optional", "B", "Examples show how concepts are used. They also prepare you for exam-style questions."),
            q("If your score is low in $chapterName, what is the best next step?", "Stop studying it", "Revise mistakes and retry", "Delete the chapter", "Study only another subject", "B", "Reviewing mistakes helps you find gaps. Retrying after revision builds mastery.")
        )
    }

    private fun q(text: String, a: String, b: String, c: String, d: String, correct: String, explanation: String) =
        Question(0, 0, text, a, b, c, d, correct, explanation)
}

fun determineChapterStatus(scorePercent: Float): String = when {
    scorePercent >= 80f -> "MASTERED"
    scorePercent >= 40f -> "IN_PROGRESS"
    else -> "NOT_STARTED"
}

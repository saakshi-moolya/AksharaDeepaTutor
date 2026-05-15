package com.aksharadeep.tutor

import android.app.Activity
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.os.CountDownTimer
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

class MainActivity : Activity() {
    private lateinit var db: StudyDatabase
    private var selectedSubject = "MATH"
    private var activeQuestions = emptyList<Question>()
    private var currentQuestionIndex = 0
    private val selectedAnswers = linkedMapOf<Int, String>()
    private var quizChapterId = 0
    private var timeRemaining = 300
    private var timer: CountDownTimer? = null

    private val navy = Color.rgb(13, 27, 42)
    private val navyLight = Color.rgb(26, 39, 68)
    private val gold = Color.rgb(255, 215, 0)
    private val surface = Color.rgb(245, 245, 240)
    private val textPrimary = Color.rgb(33, 33, 33)
    private val textSecondary = Color.rgb(117, 117, 117)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        db = StudyDatabase(this)
        savedInstanceState?.let {
            selectedSubject = it.getString("selectedSubject", selectedSubject)
            quizChapterId = it.getInt("quizChapterId", 0)
            currentQuestionIndex = it.getInt("currentQuestionIndex", 0)
            timeRemaining = it.getInt("timeRemaining", 300)
            activeQuestions = db.questionsByIds(it.getIntegerArrayList("questionIds").orEmpty())
            selectedAnswers.clear()
            it.getStringArrayList("answers").orEmpty().forEach { item ->
                val parts = item.split(":")
                if (parts.size == 2) selectedAnswers[parts[0].toInt()] = parts[1]
            }
        }
        if (activeQuestions.isNotEmpty()) showQuiz(quizChapterId, resume = true) else showSplash()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("selectedSubject", selectedSubject)
        outState.putInt("quizChapterId", quizChapterId)
        outState.putInt("currentQuestionIndex", currentQuestionIndex)
        outState.putInt("timeRemaining", timeRemaining)
        outState.putIntegerArrayList("questionIds", ArrayList(activeQuestions.map { it.questionId }))
        outState.putStringArrayList("answers", ArrayList(selectedAnswers.map { "${it.key}:${it.value}" }))
    }

    override fun onDestroy() {
        timer?.cancel()
        db.close()
        super.onDestroy()
    }

    private fun showSplash() {
        timer?.cancel()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(navy)
            setPadding(dp(28), dp(28), dp(28), dp(28))
        }
        root.addView(text("Akshara Deepa", 30f, gold, bold = true, gravity = Gravity.CENTER))
        root.addView(text("Offline SSLC study companion", 16f, Color.WHITE, gravity = Gravity.CENTER).withTop(10))
        root.postDelayed({ showSubjects() }, 1200)
        setContentView(root)
    }

    private fun showSubjects() {
        timer?.cancel()
        setContentView(page("Choose your subject") {
            db.subjects().forEach { addView(subjectCard(it)) }
            addView(navBar())
        })
    }

    private fun subjectCard(subject: Subject): View = card(Color.parseColor(subject.colorHex)).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setOnClickListener {
            selectedSubject = subject.subjectId
            showDashboard(subject.subjectId)
        }
        addView(text(subjectIcon(subject.subjectId), 30f, Color.WHITE, bold = true).fixedWidth(56))
        addView(LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            addView(text(subject.name, 22f, Color.WHITE, bold = true))
            addView(text("${db.totalCount(subject.subjectId)} chapters ready", 14f, Color.WHITE))
        })
        addView(text(">", 26f, Color.WHITE, bold = true))
    }
    private fun showDashboard(subjectId: String) {
        val subject = db.subject(subjectId) ?: return showSubjects()
        val chapters = db.chapters(subjectId)
        val mastered = chapters.count { it.status == "MASTERED" }
        val learning = chapters.count { it.status == "IN_PROGRESS" }
        val percent = db.progressVelocity(subjectId).toInt()
        val goal = db.dailyGoalChapter(subjectId)
        setContentView(page("${subject.name} Mission Map") {
            addView(metricCard("Progress velocity", "$percent%", "Mastered $mastered of ${chapters.size} chapters"))
            addView(progress(percent).withTop(8))
            addView(metricCard("Chapter status", "Mastered $mastered | Learning $learning", "Not started ${chapters.size - mastered - learning}"))
            addView(metricCard("Daily goal", goal?.chapterName ?: "All caught up", "Complete one chapter today"))
            addView(metricCard("Study streak", "${db.studyStreakDays()} days", "Scores are saved offline on this phone"))
            addView(button("Open Chapters") { showSyllabus(subjectId) })
            addView(navBar())
        })
    }

    private fun showSyllabus(subjectId: String, filter: String = "ALL") {
        val subject = db.subject(subjectId) ?: return showSubjects()
        val chapters = db.chapters(subjectId).filter { filter == "ALL" || it.status == filter }
        setContentView(page("${subject.name} Chapters") {
            addView(filterRow(subjectId, filter))
            if (chapters.isEmpty()) {
                addView(metricCard("No chapters here", "Try another filter", "Your saved progress will appear here."))
            } else {
                chapters.forEach { addView(chapterRow(it)) }
            }
            addView(navBar())
        })
    }

    private fun filterRow(subjectId: String, active: String): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        listOf("ALL", "NOT_STARTED", "IN_PROGRESS", "MASTERED").forEach { filter ->
            addView(Button(this@MainActivity).apply {
                text = filter.replace("_", " ")
                textSize = 11f
                setTextColor(if (filter == active) navy else Color.WHITE)
                setBackgroundColor(if (filter == active) gold else navyLight)
                minHeight = dp(48)
                isAllCaps = false
                setOnClickListener { showSyllabus(subjectId, filter) }
            }.weighted())
        }
    }

    private fun chapterRow(chapter: Chapter): View = card(Color.WHITE).apply {
        orientation = LinearLayout.VERTICAL
        val latest = db.latestScore(chapter.chapterId)
        addView(text("Chapter ${chapter.chapterNumber}: ${chapter.chapterName}", 18f, textPrimary, bold = true))
        addView(text("${statusLabel(chapter.status)}  ${latest?.let { "Last score ${it.scorePercent.toInt()}%" } ?: "Not attempted yet"}", 14f, textSecondary).withTop(4))
        addView(button(when (chapter.status) {
            "MASTERED" -> "Revise"
            "IN_PROGRESS" -> "Continue"
            else -> "Start Quiz"
        }) { showQuiz(chapter.chapterId) }.withTop(10))
    }

    private fun showQuiz(chapterId: Int, resume: Boolean = false) {
        val chapter = db.chapter(chapterId) ?: return showSubjects()
        quizChapterId = chapterId
        if (!resume) {
            timer?.cancel()
            activeQuestions = db.questions(chapterId)
            currentQuestionIndex = 0
            selectedAnswers.clear()
            timeRemaining = 300
        }
        if (activeQuestions.isEmpty()) {
            setContentView(page("Quiz") {
                addView(metricCard("Questions coming soon!", "No quiz found", "Please choose another chapter for now."))
                addView(button("Back to Chapters") { showSyllabus(chapter.subjectId) })
            })
            return
        }
        startTimer()
        renderQuestion()
    }

    private fun renderQuestion() {
        val question = activeQuestions[currentQuestionIndex]
        val timerColor = when {
            timeRemaining >= 180 -> Color.rgb(67, 160, 71)
            timeRemaining >= 60 -> Color.rgb(255, 160, 0)
            else -> Color.rgb(211, 47, 47)
        }
        setContentView(page("Quiz") {
            addView(text("Question ${currentQuestionIndex + 1} of ${activeQuestions.size}", 14f, textSecondary, bold = true))
            addView(text(formatTime(timeRemaining), 24f, timerColor, bold = true, gravity = Gravity.CENTER).withTop(4))
            addView(metricCard("Question", question.questionText, "Choose one answer"))
            listOf("A" to question.optionA, "B" to question.optionB, "C" to question.optionC, "D" to question.optionD).forEach { (key, value) ->
                val isSelected = selectedAnswers[question.questionId] == key
                addView(optionButton("$key. $value", isSelected) {
                    selectedAnswers[question.questionId] = key
                    renderQuestion()
                })
            }
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(button("Previous") {
                    if (currentQuestionIndex > 0) {
                        currentQuestionIndex--
                        renderQuestion()
                    }
                }.weighted())
                addView(button(if (currentQuestionIndex == activeQuestions.lastIndex) "Submit" else "Next") {
                    if (currentQuestionIndex == activeQuestions.lastIndex) submitQuiz() else {
                        currentQuestionIndex++
                        renderQuestion()
                    }
                }.weighted())
            }.withTop(12))
        })
    }
    private fun submitQuiz() {
        timer?.cancel()
        val chapter = db.chapter(quizChapterId) ?: return showSubjects()
        val correct = activeQuestions.count { selectedAnswers[it.questionId] == it.correctOption }
        val percent = correct * 100f / activeQuestions.size
        db.insertScore(Score(0, chapter.chapterId, chapter.subjectId, percent, correct, activeQuestions.size, 300 - timeRemaining, System.currentTimeMillis()))
        db.updateChapterStatus(chapter.chapterId, determineChapterStatus(percent))
        showReview(chapter.chapterId, percent.toInt(), correct, 300 - timeRemaining)
    }

    private fun showReview(chapterId: Int, score: Int, correct: Int, timeTaken: Int) {
        val chapter = db.chapter(chapterId) ?: return showSubjects()
        val headerColor = when {
            score >= 80 -> Color.rgb(67, 160, 71)
            score >= 60 -> Color.rgb(21, 101, 192)
            else -> Color.rgb(230, 81, 0)
        }
        val badge = when {
            score >= 80 -> "MASTERED"
            score >= 60 -> "IN PROGRESS"
            else -> "NEEDS REVISION"
        }
        setContentView(page("Review") {
            addView(card(headerColor).apply {
                orientation = LinearLayout.VERTICAL
                addView(text("$score%", 36f, Color.WHITE, bold = true, gravity = Gravity.CENTER))
                addView(text("$correct/${activeQuestions.size} correct | ${timeTaken}s", 16f, Color.WHITE, gravity = Gravity.CENTER))
                addView(text(badge, 14f, Color.WHITE, bold = true, gravity = Gravity.CENTER).withTop(6))
            })
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(button("Retry") { showQuiz(chapterId) }.weighted())
                addView(button("Analytics") { showAnalytics() }.weighted())
            })
            activeQuestions.forEachIndexed { index, q ->
                val chosen = selectedAnswers[q.questionId]
                val ok = chosen == q.correctOption
                addView(card(if (ok) Color.rgb(232, 245, 233) else Color.rgb(255, 235, 238)).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(text("${index + 1}. ${q.questionText}", 16f, textPrimary, bold = true))
                    addView(text("Your answer: ${chosen ?: "Skipped"}   Correct: ${q.correctOption}", 14f, textSecondary).withTop(4))
                    if (!ok) addView(text(q.explanation, 14f, Color.rgb(90, 65, 0)).withTop(8))
                })
            }
            addView(metricCard("Next step", if (score >= 80) "Revise tomorrow" else "Review mistakes and retry", "Small daily practice builds mastery."))
            addView(button("Back to ${db.subject(chapter.subjectId)?.name ?: "Subject"}") { showDashboard(chapter.subjectId) })
        })
    }

    private fun showAnalytics() {
        val math = db.averageScore("MATH")
        val sci = db.averageScore("SCI")
        val soc = db.averageScore("SOC")
        val scores = listOf(math, sci, soc)
        val overall = if (scores.any { it > 0f }) scores.average().toInt() else 0
        val weak = db.allChapters().mapNotNull { chapter ->
            val latest = db.latestScore(chapter.chapterId)
            if (latest != null && latest.scorePercent < 60f) chapter.chapterName else null
        }
        setContentView(page("Strength Map") {
            if (db.allScores().isEmpty()) {
                addView(metricCard("Take your first quiz!", "Analytics will appear here", "Scores update right after every quiz."))
            } else {
                addView(metricCard("Overall mastery", "$overall%", "Average across Math, Science and Social Studies"))
                addView(RadarView(this@MainActivity, scores).withHeight(240))
                addView(metricCard("Mathematics", "${math.toInt()}%", trend(math)))
                addView(metricCard("Science", "${sci.toInt()}%", trend(sci)))
                addView(metricCard("Social Studies", "${soc.toInt()}%", trend(soc)))
                addView(metricCard("Gap areas", if (weak.isEmpty()) "No weak chapters yet" else weak.joinToString(", "), "Chapters below 60% need revision"))
            }
            addView(navBar())
        })
    }

    private fun page(title: String, body: LinearLayout.() -> Unit): View {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(22), dp(18), dp(22))
            setBackgroundColor(surface)
            addView(text(title, 24f, navy, bold = true))
            body()
        }
        return ScrollView(this).apply {
            setBackgroundColor(surface)
            addView(content)
        }
    }

    private fun navBar(): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        setPadding(0, dp(12), 0, 0)
        addView(button("Home") { showSubjects() }.weighted())
        addView(button("Strength Map") { showAnalytics() }.weighted())
        addView(button("Goal") { showDashboard(selectedSubject) }.weighted())
    }

    private fun metricCard(title: String, value: String, subtitle: String): View = card(Color.WHITE).apply {
        orientation = LinearLayout.VERTICAL
        addView(text(title, 14f, textSecondary, bold = true))
        addView(text(value, 22f, textPrimary, bold = true).withTop(4))
        addView(text(subtitle, 14f, textSecondary).withTop(4))
    }

    private fun progress(percent: Int): View = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
        max = 100
        progress = percent
        minHeight = dp(20)
    }

    private fun optionButton(label: String, selected: Boolean, action: () -> Unit): Button = button(label, action).apply {
        setTextColor(if (selected) navy else textPrimary)
        setBackgroundColor(if (selected) gold else Color.WHITE)
        gravity = Gravity.CENTER_VERTICAL
    }

    private fun button(label: String, action: () -> Unit): Button = Button(this).apply {
        text = label
        textSize = 14f
        minHeight = dp(48)
        isAllCaps = false
        setTextColor(Color.WHITE)
        setBackgroundColor(navyLight)
        setOnClickListener { action() }
    }

    private fun card(color: Int): LinearLayout = LinearLayout(this).apply {
        setBackgroundColor(color)
        setPadding(dp(16), dp(14), dp(16), dp(14))
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            setMargins(0, dp(12), 0, 0)
        }
    }

    private fun text(value: String, size: Float, color: Int, bold: Boolean = false, gravity: Int = Gravity.START): TextView =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            this.gravity = gravity
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
            includeFontPadding = true
        }

    private fun startTimer() {
        timer?.cancel()
        timer = object : CountDownTimer(timeRemaining * 1000L, 1000L) {
            override fun onTick(millisUntilFinished: Long) {
                timeRemaining = (millisUntilFinished / 1000L).toInt()
            }

            override fun onFinish() {
                timeRemaining = 0
                submitQuiz()
            }
        }.start()
    }

    private fun subjectIcon(id: String) = when (id) {
        "MATH" -> "#"
        "SCI" -> "*"
        else -> "@"
    }

    private fun statusLabel(status: String) = when (status) {
        "MASTERED" -> "Mastered"
        "IN_PROGRESS" -> "Learning"
        else -> "Not started"
    }

    private fun trend(score: Float) = when {
        score >= 80 -> "Strong area"
        score >= 60 -> "Improving"
        score > 0 -> "Needs revision"
        else -> "No quiz taken yet"
    }

    private fun formatTime(seconds: Int): String = "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun View.withTop(top: Int): View = apply {
        layoutParams = (layoutParams as? LinearLayout.LayoutParams
            ?: LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)).apply {
            setMargins(leftMargin, dp(top), rightMargin, bottomMargin)
        }
    }

    private fun View.fixedWidth(width: Int): View = apply {
        layoutParams = LinearLayout.LayoutParams(dp(width), LinearLayout.LayoutParams.WRAP_CONTENT)
    }

    private fun View.weighted(): View = apply {
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            setMargins(dp(3), dp(6), dp(3), 0)
        }
    }

    private fun View.withHeight(height: Int): View = apply {
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(height)).apply {
            setMargins(0, dp(12), 0, 0)
        }
    }
}

class RadarView(context: android.content.Context, private val scores: List<Float>) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f + 8f
        val radius = min(width, height) * 0.34f
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f
        paint.color = Color.rgb(180, 180, 180)
        for (ring in 1..4) drawPolygon(canvas, cx, cy, radius * ring / 4f)
        paint.color = Color.rgb(13, 27, 42)
        paint.textSize = 28f
        listOf("Math", "Science", "Social").forEachIndexed { index, label ->
            val angle = -Math.PI / 2 + index * 2 * Math.PI / 3
            canvas.drawText(label, cx + cos(angle).toFloat() * (radius + 34f) - 34f, cy + sin(angle).toFloat() * (radius + 34f), paint)
        }
        val points = scores.mapIndexed { index, score ->
            val angle = -Math.PI / 2 + index * 2 * Math.PI / 3
            Pair(cx + cos(angle).toFloat() * radius * (score / 100f), cy + sin(angle).toFloat() * radius * (score / 100f))
        }
        val path = android.graphics.Path()
        points.forEachIndexed { index, p -> if (index == 0) path.moveTo(p.first, p.second) else path.lineTo(p.first, p.second) }
        path.close()
        paint.color = Color.argb(120, 255, 215, 0)
        paint.style = Paint.Style.FILL
        canvas.drawPath(path, paint)
        paint.color = Color.rgb(255, 193, 7)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 5f
        canvas.drawPath(path, paint)
    }

    private fun drawPolygon(canvas: Canvas, cx: Float, cy: Float, radius: Float) {
        val path = android.graphics.Path()
        for (index in 0..2) {
            val angle = -Math.PI / 2 + index * 2 * Math.PI / 3
            val x = cx + cos(angle).toFloat() * radius
            val y = cy + sin(angle).toFloat() * radius
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        canvas.drawPath(path, paint)
    }
}

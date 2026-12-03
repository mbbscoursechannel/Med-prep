package com.medprep.app

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.documentfile.provider.DocumentFile
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.util.regex.Pattern

class MainActivity : AppCompatActivity() {
    private val pickFolder = 100
    private val pickPdf = 101
    private lateinit var status: TextView
    private lateinit var list: LinearLayout
    private var folder: DocumentFile? = null
    private val prefs by lazy { getSharedPreferences("medprep", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PDFBoxResourceLoader.init(applicationContext)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 24, 24, 24)
            setBackgroundColor(0xFFF3F7F4.toInt())
        }
        val title = TextView(this).apply {
            text = "MED PREP\nNEET PG • INI-CET"
            textSize = 25f; setTextColor(0xFF173D36.toInt())
        }
        root.addView(title)
        val intro = TextView(this).apply {
            text = "Offline study library • Videos • PDFs • MCQ extraction"
            textSize = 14f
        }
        root.addView(intro)
        root.addView(makeButton("Choose video folder (one time)") { chooseFolder() })
        root.addView(makeButton("Import Question PDF") { choosePdf() })
        root.addView(makeButton("Refresh video list") { showVideos() })
        status = TextView(this).apply { text = "Choose your study folder to begin."; textSize = 14f }
        root.addView(status)
        val scroll = ScrollView(this)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(list)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)

        val saved = prefs.getString("tree_uri", null)
        if (saved != null) {
            try {
                val uri = Uri.parse(saved)
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                folder = DocumentFile.fromTreeUri(this, uri)
                showVideos()
            } catch (_: Exception) { status.text = "Folder permission expired. Please choose the folder again." }
        }
    }

    private fun makeButton(label: String, action: () -> Unit) = Button(this).apply {
        text = label; setOnClickListener { action() }
    }

    private fun chooseFolder() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        startActivityForResult(i, pickFolder)
    }

    private fun choosePdf() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE); type = "application/pdf"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivityForResult(i, pickPdf)
    }

    @Deprecated("Legacy result API used for broad Android compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != Activity.RESULT_OK || data?.data == null) return
        val uri = data.data!!
        if (requestCode == pickFolder) {
            val flags = data.flags and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            contentResolver.takePersistableUriPermission(uri, flags)
            prefs.edit().putString("tree_uri", uri.toString()).apply()
            folder = DocumentFile.fromTreeUri(this, uri)
            showVideos()
        } else if (requestCode == pickPdf) {
            extractPdf(uri)
        }
    }

    private fun showVideos() {
        list.removeAllViews()
        val dir = folder
        if (dir == null) { status.text = "No folder selected."; return }
        val videos = mutableListOf<DocumentFile>()
        fun walk(d: DocumentFile) {
            d.listFiles().forEach { f ->
                if (f.isDirectory) walk(f)
                else if ((f.type ?: "").startsWith("video/")) videos.add(f)
            }
        }
        walk(dir)
        status.text = "Found ${videos.size} videos. Files stay in their original folders; no duplicate 200 GB copy."
        videos.take(500).forEach { f ->
            val b = Button(this).apply {
                text = f.name ?: "Video"
                gravity = Gravity.START
                setOnClickListener { playVideo(f.uri) }
            }
            list.addView(b)
        }
        if (videos.isEmpty()) status.text = "No videos found. Choose the folder that contains your lectures."
    }

    private fun playVideo(uri: Uri) {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, contentResolver.getType(uri) ?: "video/*")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try { startActivity(intent) } catch (_: Exception) {
            Toast.makeText(this, "No video player found on this phone.", Toast.LENGTH_LONG).show()
        }
    }

    private fun extractPdf(uri: Uri) {
        try {
            contentResolver.openInputStream(uri).use { input ->
                if (input == null) throw Exception("Cannot open PDF")
                val doc = PDDocument.load(input)
                val text = PDFTextStripper().getText(doc)
                doc.close()
                val found = parseMcqs(text)
                status.text = "PDF read. Detected ${found.size} possible MCQs. Please verify questions and answer key."
                list.removeAllViews()
                found.take(100).forEachIndexed { idx, q ->
                    val tv = TextView(this).apply {
                        text = "${idx + 1}. ${q.question}\nA. ${q.options.getOrNull(0) ?: ""}\nB. ${q.options.getOrNull(1) ?: ""}\nC. ${q.options.getOrNull(2) ?: ""}\nD. ${q.options.getOrNull(3) ?: ""}\n"
                        textSize = 14f; setPadding(8, 12, 8, 12)
                    }
                    list.addView(tv)
                }
                if (found.isEmpty()) status.text = "No MCQ pattern detected. Scanned PDFs need OCR; this starter build handles selectable text PDFs."
            }
        } catch (e: Exception) {
            status.text = "Could not read this PDF: ${e.message}"
        }
    }

    data class Mcq(val question: String, val options: List<String>)
    private fun parseMcqs(raw: String): List<Mcq> {
        val normalized = raw.replace("\r", "\n").replace(Regex("[\\t ]+"), " ")
        val blocks = normalized.split(Regex("(?m)(?=^\\s*(?:Q\\.?\\s*)?\\d{1,4}[.)])"))
        val out = mutableListOf<Mcq>()
        for (block in blocks) {
            val a = Regex("(?s)(.*?)\\bA[.)]\\s*(.*?)\\bB[.)]\\s*(.*?)\\bC[.)]\\s*(.*?)\\bD[.)]\\s*(.*)").find(block) ?: continue
            val q = a.groupValues[1].trim()
            val opts = a.groupValues.drop(2).take(4).map { it.substringBefore(Regex("\\n\\s*(?:Answer|Ans|Explanation)\\b", RegexOption.IGNORE_CASE)).trim() }
            if (q.length > 8 && opts.all { it.isNotBlank() }) out.add(Mcq(q, opts))
        }
        return out
    }
}

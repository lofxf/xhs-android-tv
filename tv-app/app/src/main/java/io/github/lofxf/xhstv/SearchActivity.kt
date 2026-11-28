package io.github.lofxf.xhstv

import android.os.Bundle
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class SearchActivity : AppCompatActivity() {

    private lateinit var grid: NoteGrid
    private lateinit var keyword: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_search)
        grid = NoteGrid(this, findViewById(R.id.grid), findViewById(R.id.status))
        keyword = findViewById(R.id.keyword)
        keyword.setOnEditorActionListener { _, actionId, event ->
            val enter = event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE || enter) {
                search()
                true
            } else {
                false
            }
        }
        findViewById<TextView>(R.id.go).setOnClickListener { search() }
        keyword.requestFocus()
    }

    override fun onResume() {
        super.onResume()
        grid.sync()
    }

    private fun search() {
        val text = keyword.text.toString().trim()
        if (text.isEmpty()) return
        (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(keyword.windowToken, 0)
        grid.show(SearchFeed(text), focusFirst = true)
    }
}

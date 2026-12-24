package app.casinha

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.casinha.ui.components.AppTab

class MainActivity : ComponentActivity() {
    /** Aba pedida pelo aviso tocado; fica nula depois que o app a abre. */
    private var requestedTab by mutableStateOf<AppTab?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) requestedTab = tabOf(intent)
        setContent { CasinhaApp(requestedTab, onTabOpened = { requestedTab = null }) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        tabOf(intent)?.let { requestedTab = it }
    }

    private fun tabOf(intent: Intent?): AppTab? =
        intent?.getStringExtra(EXTRA_TAB)?.let { name -> AppTab.entries.firstOrNull { it.name == name } }

    companion object {
        const val EXTRA_TAB = "app.casinha.TAB"
    }
}

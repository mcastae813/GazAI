package com.gazai.fuel.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.gazai.fuel.data.Catalog
import com.gazai.fuel.data.CatalogModel
import com.gazai.fuel.data.PictureCredit

/** Under a large catalogue picture: that it is only of the model, and who made it. Tapping it shows the rest. */
@Composable
fun PictureNote(model: CatalogModel, modifier: Modifier = Modifier, edge: Dp = EDGE) {
    val ctx = LocalContext.current.applicationContext
    val credit by produceState<PictureCredit?>(null, model.id) { value = Catalog.credit(ctx, model.id) }
    var open by remember(model.id) { mutableStateOf(false) }
    val c = credit
    if (open && c != null) CreditDialog(c) { open = false }
    Box(
        modifier.fillMaxWidth().clickable(enabled = c != null, role = Role.Button, onClickLabel = "show the picture's details") { open = true }
            .heightIn(min = 48.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        MutedText(
            (if (model.years.isEmpty()) "Picture of the model; yours may be another year or colour."
            else "Picture of ${article(model.years)} model; yours may be another colour or version.") + if (c == null) "" else " ${c.line}.",
            Modifier.padding(horizontal = edge, vertical = 6.dp),
        )
    }
}

/** "a 2006–2008", or "a 2026 or newer" for the current one. */
private fun article(years: String) = if (years.endsWith("–")) "a ${years.dropLast(1)} or newer" else "a $years"

/** Author, licence and where the original is. */
@Composable
private fun CreditDialog(credit: PictureCredit, onClose: () -> Unit) {
    val links = LocalUriHandler.current
    var noBrowser by remember { mutableStateOf<String?>(null) }
    fun open(address: String) {
        // Not every phone has a browser that can be asked.
        try {
            links.openUri(address)
        } catch (e: Exception) {
            noBrowser = address
        }
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(credit.model.title, style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${credit.line}.")
                MutedText("The original is \"${credit.fileName}\" on Wikimedia Commons. GazAI shows it smaller and cropped.")
                noBrowser?.let { MutedText("This phone could not open the page: $it") }
                LinkButton("See the original", { open(credit.page) })
                credit.licencePage?.let { page -> LinkButton("Read the licence", { open(page) }) }
            }
        },
        confirmButton = { TextButton(onClose) { Text("Close") } },
        containerColor = MaterialTheme.colorScheme.surface,
    )
}

/** Every picture in the catalogue with its author and licence. */
@Composable
fun PictureCredits(onClose: () -> Unit) {
    val ctx = LocalContext.current.applicationContext
    val credits by produceState<List<PictureCredit>?>(null) { value = Catalog.credits(ctx) }
    var chosen by remember { mutableStateOf<PictureCredit?>(null) }
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        chosen?.let { CreditDialog(it) { chosen = null } }
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.safeDrawingPadding()) {
                Column(Modifier.padding(start = PANEL_EDGE, end = PANEL_EDGE, top = 8.dp)) { BackTitle("Picture credits", onClose) }
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
                    item(contentType = "note") {
                        MutedText(
                            "The pictures of models come from Wikimedia Commons, thanks to the people below. GazAI shows them smaller " +
                                "and cropped. Tap one for its original and its licence. The list of models comes from Wikidata (CC0).",
                            Modifier.padding(horizontal = EDGE, vertical = 8.dp),
                        )
                    }
                    items(credits.orEmpty(), key = { it.model.id }, contentType = { "credit" }) { c ->
                        Column(
                            Modifier.fillMaxWidth().clickable(role = Role.Button) { chosen = c }.heightIn(min = 56.dp)
                                .padding(horizontal = EDGE, vertical = 8.dp),
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(
                                listOf(c.model.title, c.model.years).filter { it.isNotEmpty() }.joinToString(", "),
                                style = MaterialTheme.typography.titleSmall,
                            )
                            MutedText(c.line)
                        }
                    }
                }
            }
        }
    }
}

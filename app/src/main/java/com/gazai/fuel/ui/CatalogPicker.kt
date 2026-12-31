package com.gazai.fuel.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.gazai.fuel.data.Catalog
import com.gazai.fuel.data.CatalogBrand
import com.gazai.fuel.data.CatalogModel
import com.gazai.fuel.data.PhotoFrame
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.withContext

/** Where someone is in the list: all brands, or the models of one [brand], with what they typed to search. */
private class PickerState(type: String, brand: String?, query: String) {
    var type by mutableStateOf(type)
    var brand by mutableStateOf(brand)
    var query by mutableStateOf(query)

    fun open(name: String) {
        brand = name
        query = ""
    }

    /** One step back. False when there is nowhere to go but out. */
    fun back(): Boolean {
        when {
            query.isNotEmpty() -> query = ""
            brand != null -> brand = null
            else -> return false
        }
        return true
    }

    companion object {
        val Saver = listSaver<PickerState, String>({ listOf(it.type, it.brand.orEmpty(), it.query) }, { PickerState(it[0], it[1].ifEmpty { null }, it[2]) })
    }
}

/**
 * Full screen: choose a car or motorcycle by brand and model, or search for it. [onTypeIt] is for people whose model
 * isn't in the list, with the brand they had open.
 */
@Composable
fun CatalogPicker(type: String, make: String, onClose: () -> Unit, onTypeIt: (type: String, brand: String?) -> Unit, onPick: (CatalogModel) -> Unit) {
    val catalog = rememberCatalog()
    val state = rememberSaveable(saver = PickerState.Saver) { PickerState(type, null, "") }
    // Someone who already filled in the make goes on from there.
    var looked by rememberSaveable { mutableStateOf(false) }
    if (catalog != null && !looked) {
        looked = true
        if (make.isNotBlank()) state.brand = catalog.brands(type).firstOrNull { Catalog.plain(it.name) == Catalog.plain(make) }?.name
    }
    val back = { if (!state.back()) onClose() }

    Dialog(back, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.safeDrawingPadding()) {
                Column(Modifier.padding(start = PANEL_EDGE, end = PANEL_EDGE, top = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    BackTitle(state.brand?.let { "Pick your $it" } ?: "Find your vehicle", back)
                    SearchField(state.query, { state.query = it }, if (state.brand == null) "Search, e.g. Hilux or Pulsar" else "Search ${state.brand}")
                }
                Box(Modifier.weight(1f)) {
                    if (catalog != null) PickerList(catalog, state, onPick)
                }
                QuietButton(
                    "My model isn't here, I'll type it", { onTypeIt(state.type, state.brand) },
                    Modifier.fillMaxWidth().padding(horizontal = PANEL_EDGE, vertical = 10.dp), icon = GazIcons.Edit,
                )
            }
        }
    }
}

@Composable
private fun SearchField(query: String, onChange: (String) -> Unit, label: String) {
    val colors = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    OutlinedTextField(
        query, onChange, Modifier.fillMaxWidth(),
        placeholder = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(GazIcons.Search, contentDescription = null) },
        trailingIcon = if (query.isEmpty()) null else ({
            IconButton({ onChange("") }) { Icon(GazIcons.Close, contentDescription = "Clear the search") }
        }),
        singleLine = true, shape = MaterialTheme.shapes.medium,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search, autoCorrectEnabled = false),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = colors.surface, unfocusedContainerColor = colors.surface, unfocusedBorderColor = colors.outline,
        ),
    )
}

@Composable
private fun PickerList(catalog: Catalog, state: PickerState, onPick: (CatalogModel) -> Unit) {
    val query = state.query.trim()
    // Every place has its own scroll position, so going back to the brands is going back to the same brand.
    key(state.type, state.brand, query.isEmpty()) {
        val list = rememberLazyListState()
        val focus = LocalFocusManager.current
        // The keyboard makes room as soon as someone looks through what was found.
        LaunchedEffect(list) { snapshotFlow { list.isScrollInProgress }.filter { it }.collect { focus.clearFocus() } }
        // The words of thousands of models are compared off the main thread; the last results stay until then.
        val found by produceState<Pair<String, List<CatalogModel>>?>(null, query, state.type, state.brand) {
            value = if (query.isEmpty()) null else withContext(Dispatchers.Default) { query to catalog.search(query, state.type, state.brand) }
        }
        if (query.isNotEmpty()) LaunchedEffect(found?.first) { list.scrollToItem(0) }

        LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(top = 8.dp, bottom = 16.dp)) {
            if (query.isNotEmpty()) {
                val results = found ?: return@LazyColumn
                if (results.second.isEmpty()) {
                    note("No model found for \"${results.first}\". Try a shorter word, or type it in yourself with the button below.")
                } else {
                    note(ABOUT_PICTURES)
                    modelRows(results.second, results.first, showBrand = state.brand == null, onPick)
                }
                return@LazyColumn
            }
            val brands = catalog.brands(state.type)
            val brand = brands.firstOrNull { it.name == state.brand }
            if (brand != null) {
                note(ABOUT_PICTURES)
                modelRows(brand.models, "", showBrand = false, onPick)
                return@LazyColumn
            }
            item(contentType = "types") {
                Row(Modifier.padding(horizontal = PANEL_EDGE), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Choice("Car", state.type == "car") { state.type = "car" }
                    Choice("Motorcycle", state.type == "motorcycle") { state.type = "motorcycle" }
                }
            }
            item(contentType = "picks") { QuickPicks(catalog.quickPicks(state.type, 14), onPick) }
            brandRows("Brands", brands.filter { it.common }, state::open)
            brandRows("More brands, A to Z", brands.filter { !it.common }, state::open)
        }
    }
}

private const val ABOUT_PICTURES = "Pictures show the model. Yours may be another year or colour."

private fun LazyListScope.note(text: String) = item(contentType = "note") {
    MutedText(text, Modifier.padding(horizontal = EDGE, vertical = 6.dp))
}

private fun LazyListScope.brandRows(title: String, brands: List<CatalogBrand>, onOpen: (String) -> Unit) {
    if (brands.isEmpty()) return
    item(contentType = "title") { SectionTitle(title, Modifier.padding(start = EDGE, end = EDGE, top = 18.dp, bottom = 4.dp)) }
    items(brands, key = { "brand ${it.name}" }, contentType = { "brand" }) { b ->
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button) { onOpen(b.name) }.heightIn(min = 56.dp)
                .padding(horizontal = EDGE, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(b.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            MutedText(if (b.count == 1) "1 model" else "${b.count} models")
            Icon(GazIcons.Forward, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun LazyListScope.modelRows(models: List<CatalogModel>, query: String, showBrand: Boolean, onPick: (CatalogModel) -> Unit) =
    items(models, key = { it.id }, contentType = { "model" }) { m ->
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button) { onPick(m) }.heightIn(min = 86.dp)
                .padding(horizontal = PANEL_EDGE, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ModelPicture(m, Modifier.width(if (largeText()) 84.dp else 104.dp).aspectRatio(1.5f).clip(MaterialTheme.shapes.small))
            Column(Modifier.weight(1f)) {
                Text(if (showBrand) m.title else m.name, style = MaterialTheme.typography.titleSmall)
                val other = remember(m, query) { m.otherNameFor(query) }
                val line = listOfNotNull(m.details.ifEmpty { null }, other?.let { "also $it" }).joinToString(" · ")
                if (line.isNotEmpty()) MutedText(line)
            }
            Icon(GazIcons.Forward, contentDescription = null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

/** The models most people here have, one tap away. */
@Composable
private fun QuickPicks(models: List<CatalogModel>, onPick: (CatalogModel) -> Unit) {
    if (models.isEmpty()) return
    Column(Modifier.padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle("Common models", Modifier.padding(horizontal = EDGE))
        LazyRow(contentPadding = PaddingValues(horizontal = PANEL_EDGE), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(models, key = { it.id }) { m ->
                Column(
                    Modifier.width(136.dp).clip(MaterialTheme.shapes.small).clickable(role = Role.Button) { onPick(m) },
                ) {
                    ModelPicture(m, Modifier.fillMaxWidth().aspectRatio(1.5f).clip(MaterialTheme.shapes.small))
                    Text(
                        m.title, Modifier.padding(horizontal = 4.dp, vertical = 6.dp), maxLines = 2, minLines = 2,
                        overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}

/** The small picture of a model in the list. The model's name is always next to it. */
@Composable
private fun ModelPicture(m: CatalogModel, modifier: Modifier) {
    val (bitmap, loading) = rememberCatalogPicture(m, keep = false, maxSide = 330)
    PictureBox(bitmap, PhotoFrame(), m.type, modifier, showDrawing = !loading)
}

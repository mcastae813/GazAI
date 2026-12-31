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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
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
import java.time.LocalDate

/** Looks like the other fields of a form, with an arrow; tapping it opens a list to choose from. */
@Composable
fun DropField(label: String, value: String, onOpen: () -> Unit, modifier: Modifier = Modifier, hint: String? = null, enabled: Boolean = true) {
    val colors = MaterialTheme.colorScheme
    Box(modifier) {
        OutlinedTextField(
            value, {}, Modifier.fillMaxWidth().focusProperties { canFocus = false }.clearAndSetSemantics {},
            enabled = enabled, readOnly = true, singleLine = true,
            label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            supportingText = hint?.let { { Text(it) } },
            trailingIcon = { Icon(GazIcons.Down, contentDescription = null) },
            shape = MaterialTheme.shapes.medium,
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = colors.surface, unfocusedContainerColor = colors.surface, unfocusedBorderColor = colors.outline,
            ),
        )
        // The text field only gives it its looks. This is what is tapped and read out.
        Box(
            Modifier.matchParentSize().clip(MaterialTheme.shapes.medium)
                .clickable(enabled, onClickLabel = "open the list", role = Role.DropdownList, onClick = onOpen)
                .semantics { contentDescription = listOfNotNull(label, value.ifEmpty { "nothing chosen" }, hint).joinToString(", ") },
        )
    }
}

/** How something that isn't in a list is typed by hand. */
private class Custom(
    /** "brand", "model" or "year". */
    val what: String,
    /** What the text box starts with. */
    val start: String = "",
    /** There is no list to choose from, so typing is all there is. */
    val only: Boolean = false,
    val number: Boolean = false,
    /** What is wrong with the text, or null. */
    val problem: (String) -> String? = { null },
    val onUse: (String) -> Unit,
)

/**
 * Full screen: an opened drop-down. The button at the bottom is always there, for what isn't in the list: it uses what
 * was typed in the search box, or asks for it when that is empty. Without [search] there is no search box.
 */
@Composable
private fun OpenList(title: String, onClose: () -> Unit, custom: Custom, search: String?, list: @Composable (query: String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    var typing by rememberSaveable { mutableStateOf(custom.only) }
    val query = text.trim()
    val back = {
        when {
            typing && !custom.only -> typing = false
            !typing && text.isNotEmpty() -> text = ""
            else -> onClose()
        }
    }
    Dialog(back, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.safeDrawingPadding()) {
                Column(Modifier.padding(start = PANEL_EDGE, end = PANEL_EDGE, top = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    BackTitle(if (typing) "Type the ${custom.what}" else title, back)
                    if (!typing && search != null) SearchField(text, { text = it }, search)
                }
                if (typing) {
                    TypeIt(custom)
                } else {
                    Box(Modifier.weight(1f)) { list(query) }
                    QuietButton(
                        if (query.isEmpty()) "My ${custom.what} isn't here" else "Use \"$query\" as the ${custom.what}",
                        { if (query.isEmpty()) typing = true else custom.onUse(query) },
                        Modifier.fillMaxWidth().padding(horizontal = PANEL_EDGE, vertical = 10.dp), icon = GazIcons.Edit,
                    )
                }
            }
        }
    }
}

@Composable
private fun TypeIt(custom: Custom) {
    var text by rememberSaveable { mutableStateOf(custom.start) }
    var problem by remember { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Column(Modifier.padding(PANEL_EDGE), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Field(
            text, { text = if (custom.number) it.filter(Char::isDigit).take(4) else it },
            custom.what.replaceFirstChar { it.uppercase() }, Modifier.focusRequester(focus),
            keyboard = if (custom.number) KeyboardOptions(keyboardType = KeyboardType.Number)
            else KeyboardOptions(capitalization = KeyboardCapitalization.Words, autoCorrectEnabled = false),
        )
        problem?.let { Notice(it, error = true) }
        MainButton("Use it", {
            problem = custom.problem(text.trim())
            if (problem == null) custom.onUse(text.trim())
        }, Modifier.fillMaxWidth(), enabled = text.isNotBlank())
    }
}

/**
 * The list of brands. Its search also finds models, so "hilux" or "pulsar" chooses brand and model at once; [onModel]
 * gets a year too when one was typed with it.
 */
@Composable
fun BrandList(type: String, brand: String, onClose: () -> Unit, onBrand: (String) -> Unit, onModel: (CatalogModel, year: Int?) -> Unit) {
    val catalog = rememberCatalog()
    val custom = Custom(
        "brand", start = if (catalog?.brand(type, brand) == null) brand else "",
        onUse = { onBrand(catalog?.brand(type, it)?.name ?: it) },
    )
    OpenList("Choose the brand", onClose, custom, "Brand or model, e.g. Hilux") { query ->
        if (catalog == null) return@OpenList
        val brands = catalog.brands(type)
        val found = searched(query, type) { catalog.search(query, type) }
        Results(query, found) {
            if (query.isEmpty()) {
                brandRows("Common brands", brands.filter { it.common }, brand, onBrand)
                brandRows("More brands, A to Z", brands.filter { !it.common }, brand, onBrand)
                return@Results
            }
            val matching = catalog.searchBrands(query, type)
            brandRows("Brands", matching, brand, onBrand)
            if (found == null) return@Results
            if (found.isNotEmpty()) {
                title("Models")
                modelRows(found, query, null, showBrand = true) { onModel(it, Catalog.yearIn(query, it)) }
            } else if (matching.isEmpty()) {
                note("Nothing called \"$query\" in the list. Try a shorter word, or use it as your own brand with the button below.")
            }
        }
    }
}

/** The models of a [brand], with pictures. For a brand that isn't in the list, the model is typed. */
@Composable
fun ModelList(type: String, brand: String, model: String, onClose: () -> Unit, onModel: (name: String, chosen: CatalogModel?) -> Unit) {
    val catalog = rememberCatalog() ?: return
    val known = catalog.brand(type, brand)
    val custom = Custom(
        "model", start = model, only = known == null,
        onUse = { text ->
            // Typed as it is in the list, it is the one in the list.
            val same = known?.models?.firstOrNull { Catalog.plain(it.name) == Catalog.plain(text) }
            onModel(same?.name ?: text, same ?: catalog.find(type, brand, text))
        },
    )
    OpenList("Choose the model", onClose, custom, "Search $brand") { query ->
        val found = searched(query, brand) { catalog.search(query, type, known?.name) }
        Results(query, found) {
            val models = (if (query.isEmpty()) known?.models else found) ?: return@Results
            if (models.isEmpty()) {
                note("No $brand called \"$query\" in the list. Try a shorter word, or use what you typed with the button below.")
                return@Results
            }
            note("Pictures show the model. Yours may be another year or colour.")
            val (common, more) = models.partition { it.common }
            if (query.isNotEmpty() || common.isEmpty() || more.isEmpty()) {
                modelRows(models, query, model, showBrand = false) { onModel(it.name, it) }
            } else {
                title("Common models")
                modelRows(common, query, model, showBrand = false) { onModel(it.name, it) }
                title("More models")
                modelRows(more, query, model, showBrand = false) { onModel(it.name, it) }
            }
        }
    }
}

/** The years to choose from, newest first: those the [model] was sold, or all of them when that isn't known. */
@Composable
fun YearList(model: CatalogModel?, year: String, onClose: () -> Unit, onYear: (String) -> Unit) {
    val latest = LocalDate.now().year + 1
    val sold = remember(model, latest) { model?.yearsSold(latest) }
    val years = sold ?: (latest downTo 1960).toList()
    val custom = Custom(
        "year", start = year, number = true,
        problem = { if ((it.toIntOrNull() ?: 0) in 1900..latest) null else "Enter a year from 1900 to $latest." }, onUse = onYear,
    )
    OpenList("Choose the year", onClose, custom, search = null) {
        // Opens where the chosen year is.
        val state = rememberLazyListState(years.indexOf(year.toIntOrNull()).coerceAtLeast(0))
        LazyColumn(Modifier.fillMaxSize(), state, contentPadding = PaddingValues(top = 4.dp, bottom = 16.dp)) {
            if (model != null && sold != null) {
                note("The years the ${model.title} was sold. If yours is another one, use the button below.")
            }
            if (year.isNotEmpty()) item(contentType = "line") { Line("No year", null, false) { onYear("") } }
            items(years, contentType = { "line" }) { y -> Line(y.toString(), null, y.toString() == year) { onYear(y.toString()) } }
        }
    }
}

/** Compares the words of thousands of models off the main thread; null until the first results are there. */
@Composable
private fun searched(query: String, place: String, search: () -> List<CatalogModel>): List<CatalogModel>? =
    produceState<List<CatalogModel>?>(null, query, place) {
        value = if (query.isEmpty()) null else withContext(Dispatchers.Default) { search() }
    }.value

/** A list with its own scroll position with and without a search. The keyboard goes once someone looks through it. */
@Composable
private fun Results(query: String, found: List<CatalogModel>?, content: LazyListScope.() -> Unit) {
    key(query.isEmpty()) {
        val state = rememberLazyListState()
        val focus = LocalFocusManager.current
        LaunchedEffect(state) { snapshotFlow { state.isScrollInProgress }.filter { it }.collect { focus.clearFocus() } }
        if (query.isNotEmpty()) LaunchedEffect(found) { state.scrollToItem(0) }
        LazyColumn(Modifier.fillMaxSize(), state, contentPadding = PaddingValues(top = 4.dp, bottom = 16.dp), content = content)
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

private fun LazyListScope.note(text: String) = item(contentType = "note") {
    MutedText(text, Modifier.padding(horizontal = EDGE, vertical = 6.dp))
}

private fun LazyListScope.title(text: String) = item(contentType = "title") {
    SectionTitle(text, Modifier.padding(start = EDGE, end = EDGE, top = 14.dp, bottom = 4.dp))
}

private fun LazyListScope.brandRows(title: String, brands: List<CatalogBrand>, chosen: String, onBrand: (String) -> Unit) {
    if (brands.isEmpty()) return
    title(title)
    items(brands, key = { "brand ${it.name}" }, contentType = { "line" }) { b ->
        val count = if (b.models.size == 1) "1 model" else "${b.models.size} models"
        Line(b.name, count, Catalog.plain(b.name) == Catalog.plain(chosen)) { onBrand(b.name) }
    }
}

/** One line of a list, with a tick when it is the current choice. */
@Composable
private fun Line(text: String, side: String?, chosen: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(chosen, role = Role.RadioButton, onClick = onClick).heightIn(min = 54.dp)
            .padding(horizontal = EDGE, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        if (side != null) MutedText(side)
        if (chosen) Icon(GazIcons.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
    }
}

private fun LazyListScope.modelRows(
    models: List<CatalogModel>, query: String, chosen: String?, showBrand: Boolean, onPick: (CatalogModel) -> Unit,
) = items(models, key = { it.id }, contentType = { "model" }) { m ->
    val current = chosen != null && Catalog.plain(chosen) == Catalog.plain(m.name)
    Row(
        Modifier.fillMaxWidth().selectable(current, role = Role.RadioButton) { onPick(m) }.heightIn(min = 86.dp)
            .padding(horizontal = PANEL_EDGE, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        val (bitmap, loading) = rememberCatalogPicture(m, keep = false, maxSide = 330)
        PictureBox(
            bitmap, PhotoFrame(), m.type,
            Modifier.width(if (largeText()) 84.dp else 104.dp).aspectRatio(1.5f).clip(MaterialTheme.shapes.small), showDrawing = !loading,
        )
        Column(Modifier.weight(1f)) {
            Text(if (showBrand) m.title else m.name, style = MaterialTheme.typography.titleSmall)
            val other = remember(m, query) { m.otherNameFor(query) }
            val line = listOfNotNull(m.body.ifEmpty { null }, other?.let { "also $it" }).joinToString(" · ")
            if (line.isNotEmpty()) MutedText(line)
        }
        if (current) Icon(GazIcons.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
    }
}

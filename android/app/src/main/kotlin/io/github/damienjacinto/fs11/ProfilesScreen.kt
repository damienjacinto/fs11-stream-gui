package io.github.damienjacinto.fs11

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text

@Composable
internal fun Profile.label() = name.ifEmpty { stringResource(R.string.profile_number, id) }

/** A round button. */
@Composable
private fun RoundButton(
    size: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isSelected: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Card(
        onClick = onClick,
        modifier = modifier.size(size),
        shape = CardDefaults.shape(CircleShape),
        colors = CardDefaults.colors(containerColor = colors.surfaceVariant),
        border = CardDefaults.border(
            border = if (isSelected) Border(BorderStroke(3.dp, colors.primary), shape = CircleShape) else Border.None,
            focusedBorder = Border(BorderStroke(if (size > 60.dp) 4.dp else 3.dp, colors.border), shape = CircleShape),
        ),
        scale = CardDefaults.scale(focusedScale = 1.12f),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content() }
    }
}

@Composable
private fun Picture(icon: ProfileIcon, modifier: Modifier = Modifier) =
    Image(painterResource(icon.picture), contentDescription = null, modifier = modifier.fillMaxSize())

/** The icon of the current profile. */
@Composable
internal fun ProfileButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val profile = LocalContext.current.profiles.current
    val description = stringResource(R.string.profile_button, profile.label())
    RoundButton(40.dp, onClick, modifier.semantics { contentDescription = description }) { Picture(profile.icon) }
}

/** All the icons, to choose one. */
@Composable
internal fun IconChoice(selected: ProfileIcon, onSelect: (ProfileIcon) -> Unit) {
    val current = remember { FocusRequester() }
    Column(
        // Coming from elsewhere, go to the icon selected
        Modifier.focusRestorer(current).focusGroup(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        for (row in ProfileIcon.entries.chunked(ICONS_PER_ROW)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                for (icon in row) {
                    val description = stringResource(icon.label)
                    val isSelected = icon == selected
                    var isFocused by remember { mutableStateOf(false) }
                    Box {
                        RoundButton(
                            48.dp,
                            onClick = { onSelect(icon) },
                            modifier = Modifier
                                .onFocusChanged { isFocused = it.isFocused }
                                .semantics {
                                    contentDescription = description
                                    this.selected = isSelected
                                }
                                .then(if (isSelected) Modifier.focusRequester(current) else Modifier),
                            isSelected = isSelected,
                        ) { Picture(icon, Modifier.alpha(if (isSelected || isFocused) 1f else 0.4f)) }
                        // Also seen while the icon has the focus, unlike its border: a focused card is raised
                        if (isSelected) Check(Modifier.zIndex(1f).align(Alignment.BottomEnd).offset(6.dp, 6.dp))
                    }
                }
            }
        }
    }
}

private const val ICONS_PER_ROW = 10

@Composable
private fun Check(modifier: Modifier) = Image(
    painterResource(R.drawable.check),
    contentDescription = null,
    modifier = modifier
        .size(24.dp)
        .background(MaterialTheme.colorScheme.background, CircleShape)
        .padding(2.dp)
        .background(MaterialTheme.colorScheme.primary, CircleShape)
        .padding(3.dp),
)

/** Asks who is watching. [onChosen] gets what to do to change profile, or null to keep the current one. */
@Composable
fun ProfilesScreen(onChosen: (((Fs11App) -> Unit)?) -> Unit) {
    val profiles = LocalContext.current.profiles
    var adding by remember { mutableStateOf(false) }
    BackHandler { if (adding) adding = false else onChosen(null) }
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(40.dp, Alignment.CenterVertically),
    ) {
        Text(
            stringResource(if (adding) R.string.add_profile else R.string.who_is_watching),
            color = MaterialTheme.colorScheme.onBackground,
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.displaySmall,
        )
        if (adding) {
            NewProfile(freeIcon(profiles.all), onDone = { name, icon -> onChosen { it.addProfile(name, icon) } }, onCancel = { adding = false })
        } else {
            val current = remember { FocusRequester() }
            LazyRow(
                modifier = Modifier.fillMaxWidth().focusRestorer(current),
                state = rememberLazyListState(profiles.all.indexOf(profiles.current).coerceAtLeast(0)),
                horizontalArrangement = Arrangement.spacedBy(32.dp, Alignment.CenterHorizontally),
                contentPadding = PaddingValues(horizontal = EDGE_X, vertical = 16.dp),
            ) {
                items(profiles.all, key = { it.id }) { profile ->
                    val isCurrent = profile.id == profiles.current.id
                    Named(profile.label(), isCurrent) {
                        RoundButton(
                            112.dp,
                            onClick = { onChosen(if (isCurrent) null else { app -> app.switchTo(profile) }) },
                            modifier = if (isCurrent) Modifier.focusRequester(current) else Modifier,
                        ) { Picture(profile.icon) }
                    }
                }
                item {
                    Named(stringResource(R.string.add_profile), false) {
                        RoundButton(112.dp, onClick = { adding = true }) {
                            Text("+", color = Color.White, fontSize = 56.sp, lineHeight = 56.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            LaunchedEffect(Unit) { current.requestFocus() }
        }
    }
}

@Composable
private fun Named(name: String, isCurrent: Boolean, avatar: @Composable () -> Unit) = Column(
    Modifier.width(136.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(16.dp),
) {
    avatar()
    Text(
        name,
        color = if (isCurrent) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant,
        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center,
        style = MaterialTheme.typography.titleMedium,
    )
}

@Composable
private fun NewProfile(suggested: ProfileIcon, onDone: (String, ProfileIcon) -> Unit, onCancel: () -> Unit) = Column(
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(24.dp),
) {
    val typed = rememberTextFieldState()
    var icon by remember { mutableStateOf(suggested) }
    val field = remember { FocusRequester() }
    val choice = remember { FocusRequester() }
    val done = remember { FocusRequester() }
    TextInput(
        text = typed,
        hint = stringResource(R.string.profile_name),
        keyboardOptions = PROFILE_KEYBOARD,
        onDone = { choice.requestFocus() },
        modifier = Modifier.width(420.dp).focusRequester(field),
    )
    Box(Modifier.focusRequester(choice).focusGroup()) {
        IconChoice(icon, onSelect = {
            icon = it
            done.requestFocus()
        })
    }
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Button(onClick = { onDone(typed.text.toString(), icon) }, modifier = Modifier.focusRequester(done)) { Text(stringResource(R.string.add)) }
        Button(onClick = onCancel) { Text(stringResource(R.string.cancel)) }
    }
    LaunchedEffect(Unit) { field.requestFocus() }
}

internal val PROFILE_KEYBOARD = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done)

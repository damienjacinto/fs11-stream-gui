package io.github.damienjacinto.fs11

import android.view.KeyEvent
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import kotlinx.coroutines.delay

private const val DELETE = "⌫"
private val KEYS = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf(DELETE, "0"))
private val KEY_WIDTH = 64.dp
private val ERROR = Color(0xFFFF8A7A)
private val NEXT = KeyboardOptions(imeAction = ImeAction.Next)
private val DONE = KeyboardOptions(imeAction = ImeAction.Done)

/** Asks for the parental code, [reason] saying what for. Its question can remove it instead. */
@Composable
internal fun AskCode(@StringRes reason: Int, onAllowed: () -> Unit, onDismiss: () -> Unit) = CodeDialog(onDismiss) {
    val parental = LocalContext.current.parental
    var isForgotten by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<Int?>(null) }
    var wait by remember { mutableLongStateOf(parental.waitLeft) }
    LaunchedEffect(wait > 0) {
        while (wait > 0) {
            delay(500)
            wait = parental.waitLeft
        }
    }
    @Composable
    fun Status(@StringRes help: Int) {
        val seconds = (wait + 999) / 1000
        if (wait > 0) Note(stringResource(R.string.too_many_tries, seconds.toString()), isError = true)
        else Note(stringResource(problem ?: help), isError = problem != null)
    }
    if (isForgotten) {
        val answer = rememberTextFieldState()
        val field = remember { FocusRequester() }
        val remove = remember { FocusRequester() }
        Heading(parental.question)
        Status(R.string.forgotten_help)
        TextInput(answer, stringResource(R.string.your_answer), DONE, onDone = { remove.requestFocus() }, Modifier.focusRequester(field))
        Buttons(
            R.string.remove_the_code,
            onDone = {
                when {
                    wait > 0 -> Unit
                    parental.tryAnswer(answer.text.toString()) -> {
                        onDismiss()
                        parental.remove()
                    }
                    else -> {
                        problem = R.string.wrong_answer
                        wait = parental.waitLeft
                    }
                }
            },
            onDismiss,
            Modifier.focusRequester(remove),
        )
        LaunchedEffect(Unit) { field.requestFocus() }
    } else {
        Heading(stringResource(R.string.parental_code))
        Status(reason)
        CodePad(isWaiting = wait > 0) { code ->
            if (parental.tryCode(code)) {
                onDismiss()
                onAllowed()
            } else {
                problem = R.string.wrong_code
                wait = parental.waitLeft
            }
        }
        Button(
            onClick = {
                problem = null
                isForgotten = true
            },
            colors = ButtonDefaults.colors(containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
        ) { Text(stringResource(R.string.forgotten_code)) }
    }
}

/** Asks for a new code twice, then for the question that removes it. */
@Composable
internal fun CreateCode(onDismiss: () -> Unit) = CodeDialog(onDismiss) {
    val parental = LocalContext.current.parental
    var first by remember { mutableStateOf<String?>(null) }
    var isRepeated by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<Int?>(null) }
    val code = first
    if (code == null || !isRepeated) {
        Heading(stringResource(if (code == null) R.string.new_code else R.string.repeat_code))
        Note(stringResource(problem ?: if (code == null) R.string.new_code_help else R.string.repeat_code_help), isError = problem != null)
        key(code) {
            CodePad { typed ->
                problem = null
                when (code) {
                    null -> first = typed
                    typed -> isRepeated = true
                    else -> {
                        first = null
                        problem = R.string.codes_differ
                    }
                }
            }
        }
    } else {
        val question = rememberTextFieldState()
        val answer = rememberTextFieldState()
        val (questionField, answerField, save) = remember { List(3) { FocusRequester() } }
        Heading(stringResource(R.string.if_forgotten))
        Note(stringResource(problem ?: R.string.if_forgotten_help), isError = problem != null)
        TextInput(question, stringResource(R.string.your_question), NEXT, onDone = { answerField.requestFocus() }, Modifier.focusRequester(questionField))
        TextInput(answer, stringResource(R.string.its_answer), DONE, onDone = { save.requestFocus() }, Modifier.focusRequester(answerField))
        Buttons(
            R.string.save,
            onDone = {
                if (question.text.isBlank() || simplifyAnswer(answer.text.toString()).isEmpty()) {
                    problem = R.string.both_needed
                } else {
                    parental.create(code, question.text.toString(), answer.text.toString())
                    onDismiss()
                }
            },
            onDismiss,
            Modifier.focusRequester(save),
        )
        LaunchedEffect(Unit) { questionField.requestFocus() }
    }
}

@Composable
private fun CodeDialog(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    // A dialog does not have the language chosen in the app by itself
    val context = LocalContext.current
    val resources = LocalResources.current
    val configuration = LocalConfiguration.current
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) {
        CompositionLocalProvider(LocalContext provides context, LocalResources provides resources, LocalConfiguration provides configuration) {
            Column(
                Modifier
                    .width(440.dp)
                    .popup()
                    .padding(horizontal = 28.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
                content = content,
            )
        }
    }
}

@Composable
private fun Heading(text: String) = Text(
    text,
    color = MaterialTheme.colorScheme.onSurface,
    fontWeight = FontWeight.Bold,
    textAlign = TextAlign.Center,
    style = MaterialTheme.typography.titleLarge,
)

@Composable
private fun Note(text: String, isError: Boolean) = Text(
    text,
    color = if (isError) ERROR else MaterialTheme.colorScheme.onSurfaceVariant,
    textAlign = TextAlign.Center,
    style = MaterialTheme.typography.bodyMedium,
)

@Composable
private fun Buttons(@StringRes label: Int, onDone: () -> Unit, onCancel: () -> Unit, modifier: Modifier) =
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Button(onClick = onDone, modifier = modifier) { Text(stringResource(label)) }
        Button(onClick = onCancel) { Text(stringResource(R.string.cancel)) }
    }

/** The digits, chosen with the arrows and OK, or typed. Gives all of them to [onCode] at the last one. */
@Composable
private fun CodePad(isWaiting: Boolean = false, onCode: (String) -> Unit) {
    var typed by remember { mutableStateOf("") }
    val first = remember { FocusRequester() }
    val delete = stringResource(R.string.delete_digit)
    LaunchedEffect(Unit) { first.requestFocus() }
    fun press(key: String) {
        if (isWaiting) return
        typed = if (key == DELETE) typed.dropLast(1) else typed + key
        if (typed.length == Parental.LENGTH) typed.let {
            typed = ""
            onCode(it)
        }
    }
    Column(
        Modifier.onPreviewKeyEvent { event ->
            val key = keyOf(event.nativeKeyEvent.keyCode) ?: return@onPreviewKeyEvent false
            if (event.nativeKeyEvent.action == KeyEvent.ACTION_DOWN && event.nativeKeyEvent.repeatCount == 0) press(key)
            true
        },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            val color = MaterialTheme.colorScheme.primary
            repeat(Parental.LENGTH) {
                Box(Modifier.size(14.dp).border(2.dp, color, CircleShape).background(if (it < typed.length) color else Color.Transparent, CircleShape))
            }
        }
        Column(Modifier.alpha(if (isWaiting) 0.35f else 1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (row in KEYS) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (key in row) {
                        Button(
                            onClick = { press(key) },
                            modifier = Modifier.width(KEY_WIDTH).then(if (key == "1") Modifier.focusRequester(first) else Modifier),
                            shape = ButtonDefaults.shape(RoundedCornerShape(8.dp)),
                        ) {
                            Text(
                                key,
                                Modifier.weight(1f).semantics { if (key == DELETE) contentDescription = delete },
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Some remotes have digits, and keyboards do. */
private fun keyOf(code: Int) = when (code) {
    in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> "${code - KeyEvent.KEYCODE_0}"
    in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> "${code - KeyEvent.KEYCODE_NUMPAD_0}"
    KeyEvent.KEYCODE_DEL -> DELETE
    else -> null
}

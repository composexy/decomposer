package com.decomposer.ui

import androidx.compose.foundation.HorizontalScrollbar
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Checkbox
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.decomposer.ir.IrProcessor
import com.decomposer.runtime.connection.model.ProjectSnapshot
import com.decomposer.runtime.connection.model.VirtualFileIr
import com.decomposer.server.Session
import kotlinx.serialization.json.Json
import java.nio.file.Paths

@Composable
fun IrPanel(
    modifier: Modifier = Modifier,
    session: Session,
    irProcessor: IrProcessor,
    filePath: String?,
    projectSnapshot: ProjectSnapshot,
    highlight: Pair<Int, Int>?,
    onShowPopup: (@Composable () -> Unit) -> Unit,
    onShowWindow: (Pair<String, @Composable () -> Unit>) -> Unit
) {
    var compose by remember { mutableStateOf(true) }
    var kotlinLike by remember { mutableStateOf(true) }
    var wrapCodeBlock by remember { mutableStateOf(true) }
    var renderOperator by remember { mutableStateOf(true) }
    var kotlinLikeIr by remember { mutableStateOf<AnnotatedString?>(null) }
    var standardIr by remember { mutableStateOf<String?>(null) }

    var searchText by remember { mutableStateOf("") }
    var currentMatchIndex by remember { mutableStateOf(0) }
    var pendingRolloverDown by remember { mutableStateOf(false) }
    var pendingRolloverUp by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
    ) {
        val kotlinLikeIrDump = kotlinLikeIr
        val standardIrDump = standardIr
        if (kotlinLikeIrDump == null || standardIrDump == null) {
            DefaultPanelText(
                text = """
                    Select a file to view ir!
                """.trimIndent(),
                modifier = Modifier.align(Alignment.Center)
            )
        } else {
            val codeText = if (kotlinLike) kotlinLikeIrDump.text else standardIrDump
            val matches = remember(codeText, searchText) {
                findAllOccurrences(codeText, searchText)
            }

            LaunchedEffect(matches, searchText) {
                currentMatchIndex = 0
                pendingRolloverDown = false
                pendingRolloverUp = false
            }

            val onNextMatch = {
                if (matches.isNotEmpty()) {
                    if (currentMatchIndex < matches.size - 1) {
                        currentMatchIndex++
                        pendingRolloverDown = false
                        pendingRolloverUp = false
                    } else {
                        if (pendingRolloverDown) {
                            currentMatchIndex = 0
                            pendingRolloverDown = false
                            pendingRolloverUp = false
                        } else {
                            pendingRolloverDown = true
                            pendingRolloverUp = false
                        }
                    }
                }
            }

            val onPreviousMatch = {
                if (matches.isNotEmpty()) {
                    if (currentMatchIndex > 0) {
                        currentMatchIndex--
                        pendingRolloverDown = false
                        pendingRolloverUp = false
                    } else {
                        if (pendingRolloverUp) {
                            currentMatchIndex = matches.size - 1
                            pendingRolloverDown = false
                            pendingRolloverUp = false
                        } else {
                            pendingRolloverUp = true
                            pendingRolloverDown = false
                        }
                    }
                }
            }

            Column(modifier = Modifier.fillMaxSize()) {
                Row(modifier = Modifier.fillMaxWidth().wrapContentHeight()) {
                    ComposeToggle(
                        text = "Compose",
                        checked = compose,
                        onCheckedChanged = {
                            compose = !compose
                        }
                    )
                    ComposeToggle(
                        text = "Kotlin like",
                        checked = kotlinLike,
                        onCheckedChanged = {
                            kotlinLike = !kotlinLike
                        }
                    )
                    ComposeToggle(
                        text = "Wrap code block",
                        checked = wrapCodeBlock,
                        onCheckedChanged = {
                            wrapCodeBlock = !wrapCodeBlock
                        }
                    )
                    ComposeToggle(
                        text = "Render operators",
                        checked = renderOperator,
                        onCheckedChanged = {
                            renderOperator = !renderOperator
                        }
                    )
                }

                CodeSearchBar(
                    searchText = searchText,
                    onSearchTextChange = {
                        searchText = it
                    },
                    matchesCount = matches.size,
                    currentMatchIndex = currentMatchIndex,
                    pendingRolloverDown = pendingRolloverDown,
                    pendingRolloverUp = pendingRolloverUp,
                    onNextMatch = onNextMatch,
                    onPreviousMatch = onPreviousMatch
                )

                CodeContent(
                    filePath = filePath,
                    kotlinLikeIr = kotlinLikeIrDump,
                    standardIr = standardIrDump,
                    kotlinLike = kotlinLike,
                    highlight = highlight,
                    searchText = searchText,
                    matches = matches,
                    currentMatchIndex = currentMatchIndex
                )
            }
        }
    }

    val theme = LocalTheme.current

    LaunchedEffect(filePath, compose, session.sessionId, highlight, wrapCodeBlock, renderOperator) {
        if (filePath != null) {
            val packageName = projectSnapshot.packagesByPath[filePath]
            val virtualFileIr = session.getVirtualFileIr(filePath)
            if (!virtualFileIr.isEmpty) {
                irProcessor.processVirtualFileIr(virtualFileIr)
                val kotlinFile = if (compose) {
                    irProcessor.composedFile(filePath)
                } else {
                    irProcessor.originalFile(filePath)
                }
                val irVisualBuilder = IrVisualBuilder(
                    kotlinFile = kotlinFile,
                    packageName = packageName,
                    wrapCodeBlock = wrapCodeBlock,
                    renderOperator = renderOperator,
                    theme = theme,
                    highlights = highlight?.let { listOf(it) } ?: emptyList()
                ) {
                    onShowWindow(
                        "Binary format" to @Composable { IrDescription(it.description) }
                    )
                }
                kotlinLikeIr = irVisualBuilder.visualize().annotatedString
                standardIr = kotlinFile.standardIrDump
            } else {
                kotlinLikeIr = null
                standardIr = null
            }
        }
    }
}

@Composable
fun CodeSearchBar(
    searchText: String,
    onSearchTextChange: (String) -> Unit,
    matchesCount: Int,
    currentMatchIndex: Int,
    pendingRolloverDown: Boolean,
    pendingRolloverUp: Boolean,
    onNextMatch: () -> Unit,
    onPreviousMatch: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .height(32.dp)
                .background(
                    color = MaterialTheme.colors.surface,
                    shape = RoundedCornerShape(4.dp)
                )
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colors.onSurface.copy(alpha = 0.2f),
                    shape = RoundedCornerShape(4.dp)
                )
                .padding(horizontal = 8.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxSize()
            ) {
                Text(
                    text = "Search: ",
                    fontFamily = Fonts.jetbrainsMono(),
                    fontSize = 12.sp,
                    color = Color.Gray
                )
                BasicTextField(
                    value = searchText,
                    onValueChange = onSearchTextChange,
                    singleLine = true,
                    textStyle = TextStyle(
                        fontFamily = Fonts.jetbrainsMono(),
                        fontSize = 12.sp,
                        color = MaterialTheme.colors.onSurface
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colors.onSurface),
                    modifier = Modifier
                        .weight(1f)
                        .onPreviewKeyEvent { keyEvent ->
                            if (keyEvent.type == KeyEventType.KeyDown) {
                                when {
                                    keyEvent.key == Key.DirectionDown || (keyEvent.key == Key.Enter && !keyEvent.isShiftPressed) -> {
                                        onNextMatch()
                                        true
                                    }
                                    keyEvent.key == Key.DirectionUp || (keyEvent.key == Key.Enter && keyEvent.isShiftPressed) -> {
                                        onPreviousMatch()
                                        true
                                    }
                                    keyEvent.key == Key.Escape -> {
                                        onSearchTextChange("")
                                        true
                                    }
                                    else -> false
                                }
                            } else false
                        }
                )
                if (searchText.isNotEmpty()) {
                    val interactionSource = remember { MutableInteractionSource() }
                    Text(
                        text = "✕",
                        fontFamily = Fonts.jetbrainsMono(),
                        fontSize = 12.sp,
                        color = Color.Gray,
                        modifier = Modifier
                            .padding(start = 4.dp)
                            .hoverable(interactionSource)
                            .pointerHoverIcon(PointerIcon.Hand)
                            .clickable { onSearchTextChange("") }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(8.dp))

        if (searchText.isNotEmpty()) {
            val statusText = when {
                matchesCount == 0 -> "0 matches"
                pendingRolloverDown -> "${currentMatchIndex + 1}/$matchesCount (click ▼ to loop)"
                pendingRolloverUp -> "${currentMatchIndex + 1}/$matchesCount (click ▲ to loop)"
                else -> "${currentMatchIndex + 1}/$matchesCount"
            }
            Text(
                text = statusText,
                fontFamily = Fonts.jetbrainsMono(),
                fontSize = 11.sp,
                color = if (matchesCount == 0) Color.Red.copy(alpha = 0.8f) else Color.Gray,
                modifier = Modifier.padding(end = 8.dp)
            )
        }

        val interactionSourceUp = remember { MutableInteractionSource() }
        Box(
            modifier = Modifier
                .size(28.dp)
                .background(
                    color = if (matchesCount > 0) MaterialTheme.colors.surface else Color.Transparent,
                    shape = RoundedCornerShape(4.dp)
                )
                .border(
                    width = 1.dp,
                    color = if (matchesCount > 0) MaterialTheme.colors.onSurface.copy(alpha = 0.2f) else Color.Transparent,
                    shape = RoundedCornerShape(4.dp)
                )
                .run {
                    if (matchesCount > 0) {
                        this.hoverable(interactionSourceUp)
                            .pointerHoverIcon(PointerIcon.Hand)
                            .clickable { onPreviousMatch() }
                    } else this
                },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "▲",
                fontSize = 12.sp,
                color = if (matchesCount > 0) MaterialTheme.colors.onSurface else Color.Gray.copy(alpha = 0.4f)
            )
        }

        Spacer(modifier = Modifier.width(4.dp))

        val interactionSourceDown = remember { MutableInteractionSource() }
        Box(
            modifier = Modifier
                .size(28.dp)
                .background(
                    color = if (matchesCount > 0) MaterialTheme.colors.surface else Color.Transparent,
                    shape = RoundedCornerShape(4.dp)
                )
                .border(
                    width = 1.dp,
                    color = if (matchesCount > 0) MaterialTheme.colors.onSurface.copy(alpha = 0.2f) else Color.Transparent,
                    shape = RoundedCornerShape(4.dp)
                )
                .run {
                    if (matchesCount > 0) {
                        this.hoverable(interactionSourceDown)
                            .pointerHoverIcon(PointerIcon.Hand)
                            .clickable { onNextMatch() }
                    } else this
                },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "▼",
                fontSize = 12.sp,
                color = if (matchesCount > 0) MaterialTheme.colors.onSurface else Color.Gray.copy(alpha = 0.4f)
            )
        }
    }
}

fun findAllOccurrences(text: String, search: String, ignoreCase: Boolean = true): List<IntRange> {
    if (search.isEmpty() || text.isEmpty()) return emptyList()
    val matches = mutableListOf<IntRange>()
    var startIndex = 0
    while (startIndex < text.length) {
        val index = text.indexOf(search, startIndex, ignoreCase = ignoreCase)
        if (index == -1) break
        matches.add(index until (index + search.length))
        startIndex = index + maxOf(1, search.length)
    }
    return matches
}

@Composable
private fun IrDescription(text: String) {
    val fontSize = AppSetting.fontSize
    Text(
        modifier = Modifier.fillMaxSize(),
        text = text,
        textAlign = TextAlign.Start,
        fontFamily = Fonts.jetbrainsMono(),
        fontSize = fontSize.sp,
        fontWeight = FontWeight.Light,
        lineHeight = (fontSize * 1.5).sp,
        overflow = TextOverflow.Ellipsis,
        maxLines = Int.MAX_VALUE
    )
}

private val VirtualFileIr.isEmpty: Boolean
    get() {
        return this.composedIrFile.isEmpty() &&
                this.composedTopLevelIrClasses.isEmpty() &&
                this.originalIrFile.isEmpty() &&
                this.originalTopLevelIrClasses.isEmpty()
    }

@Composable
fun CodeContent(
    filePath: String?,
    kotlinLikeIr: AnnotatedString,
    standardIr: String,
    kotlinLike: Boolean,
    highlight: Pair<Int, Int>?,
    searchText: String = "",
    matches: List<IntRange> = emptyList(),
    currentMatchIndex: Int = 0
) {
    val currentMatchRange = matches.getOrNull(currentMatchIndex)

    val displayedCode = remember(kotlinLike, kotlinLikeIr, standardIr, searchText, matches, currentMatchIndex) {
        val baseAnnotated = if (kotlinLike) kotlinLikeIr else null
        val baseString = if (kotlinLike) kotlinLikeIr.text else standardIr

        if (searchText.isEmpty() || matches.isEmpty()) {
            baseAnnotated ?: AnnotatedString(baseString)
        } else {
            buildAnnotatedString {
                if (baseAnnotated != null) {
                    append(baseAnnotated)
                } else {
                    append(baseString)
                }
                matches.forEachIndexed { index, range ->
                    if (range.last < baseString.length) {
                        val isCurrent = (index == currentMatchIndex)
                        val style = if (isCurrent) {
                            SpanStyle(
                                background = Color(0xFFF6A000),
                                color = Color.Black,
                                fontWeight = FontWeight.Bold
                            )
                        } else {
                            SpanStyle(
                                background = Color(0x774A86E8),
                                color = Color.Unspecified
                            )
                        }
                        addStyle(style, range.first, range.last + 1)
                    }
                }
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        filePath?.let {
            DefaultPanelText(
                text = Paths.get(it).fileName.toString(),
                modifier = Modifier.fillMaxWidth()
            )
        }

        Box(modifier = Modifier.fillMaxSize()) {
            val verticalScrollState = rememberScrollState()
            val horizontalScrollState = rememberScrollState()

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(verticalScrollState)
                    .horizontalScroll(horizontalScrollState),
            ) {
                LineNumbers(
                    length = if (kotlinLike) {
                        kotlinLikeIr.lines().size
                    } else {
                        standardIr.lines().size
                    }
                )
                SelectionContainer {
                    val fontSize = AppSetting.fontSize
                    var textLayoutResult: TextLayoutResult? by remember {
                        mutableStateOf(null)
                    }
                    Text(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 8.dp),
                        text = displayedCode,
                        fontFamily = Fonts.jetbrainsMono(),
                        fontSize = fontSize.sp,
                        fontWeight = FontWeight.Light,
                        lineHeight = (fontSize * 1.5).sp,
                        onTextLayout = { textLayoutResult = it }
                    )

                    LaunchedEffect(currentMatchRange, textLayoutResult) {
                        val layoutResult = textLayoutResult ?: return@LaunchedEffect
                        currentMatchRange?.let { range ->
                            if (range.first < layoutResult.layoutInput.text.length) {
                                val top = layoutResult.getBoundingBox(range.first).top
                                val targetScroll = (top - 40).coerceAtLeast(0f)
                                verticalScrollState.animateScrollTo(targetScroll.toInt())
                            }
                        }
                    }

                    LaunchedEffect(highlight, kotlinLikeIr, textLayoutResult, searchText) {
                        if (searchText.isNotEmpty()) return@LaunchedEffect
                        val layoutResult = textLayoutResult ?: return@LaunchedEffect
                        highlight?.let { highlight ->
                            if (kotlinLike) {
                                val annotation = kotlinLikeIr.getStringAnnotations(
                                    tag = IrVisualBuilder.TAG_SOURCE_LOCATION,
                                    start = 0,
                                    end = kotlinLikeIr.text.length
                                ).firstOrNull {
                                    val location = Json.decodeFromString<SourceLocation>(it.item)
                                    highlight.first == location.sourceStartOffset
                                            && highlight.second == location.sourceEndOffset
                                }

                                if (annotation != null) {
                                    val top = layoutResult.getBoundingBox(annotation.start).top
                                    verticalScrollState.animateScrollTo(top.toInt())
                                }
                            }
                        }
                    }
                }
            }

            VerticalScrollbar(
                modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
                adapter = rememberScrollbarAdapter(verticalScrollState)
            )

            HorizontalScrollbar(
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
                adapter = rememberScrollbarAdapter(horizontalScrollState)
            )
        }
    }
}

@Composable
fun LineNumbers(
    length: Int
) {
    Column(
        modifier = Modifier
            .wrapContentWidth()
            .fillMaxHeight()
            .padding(end = 6.dp),
        horizontalAlignment = Alignment.End
    ) {
        val fontSize = AppSetting.fontSize
        for (i in 1 .. length) {
            Text(
                text = "$i",
                fontFamily = Fonts.jetbrainsMono(),
                fontSize = fontSize.sp,
                fontWeight = FontWeight.Thin,
                lineHeight = (fontSize * 1.5).sp,
                color = Color.Gray
            )
        }
    }
}

@Composable
fun ComposeToggle(
    text: String,
    checked: Boolean,
    onCheckedChanged: (Boolean) -> Unit
) {
    val scale = AppSetting.fontSize.toFloat() / 14.0f
    val interactionSource = remember { MutableInteractionSource() }
    Row(
        Modifier
            .wrapContentSize()
            .toggleable(
                value = checked,
                onValueChange = { onCheckedChanged(!checked) },
                role = Role.Checkbox
            )
            .hoverable(interactionSource)
            .pointerHoverIcon(PointerIcon.Hand)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = null,
            modifier = Modifier.scale(scale).padding(4.dp)
        )
        DefaultPanelText(text = text)
    }
}

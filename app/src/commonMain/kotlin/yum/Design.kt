package yum

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.*
import org.jetbrains.compose.resources.Font
import yum.res.*

internal val Ink = Color(0xff17181c)
internal val Ice = Color(0xffeaf2f6)
internal val Tomato = Color(0xffff6b57)
internal val Lemon = Color(0xffffd23f)
internal val Mint = Color(0xff9ee6c9)
internal val Lilac = Color(0xffc9cfff)
internal val Muted = Color(0xff4a4d57)
internal val Group.tone
    get() =
        when (this) {
            Group.Today -> Lemon
            Group.Expired -> Tomato
            Group.Soon -> Mint
            else -> Color.White
        }

private val Display = staticCompositionLocalOf<FontFamily> { FontFamily.Default }

@Composable
internal fun Theme(content: @Composable () -> Unit) {
    val body = FontFamily(Font(Res.font.manrope650), Font(Res.font.manrope800, FontWeight.Bold))
    val title = FontFamily(Font(Res.font.unbounded800))
    MaterialTheme(colorScheme = lightColorScheme(primary = Ink, surface = Ice, onSurface = Ink)) {
        CompositionLocalProvider(Display provides title) {
            ProvideTextStyle(TextStyle(fontFamily = body, fontSize = 16.sp, color = Ink), content)
        }
    }
}

@Composable
internal fun Txt(
    text: String,
    size: Int = 16,
    color: Color = Ink,
    display: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Text(
        text,
        modifier,
        fontSize = size.sp,
        lineHeight = (size * 1.3f).sp,
        color = color,
        fontFamily = if (display) Display.current else LocalTextStyle.current.fontFamily,
        fontWeight = if (display || size < 15) FontWeight.Normal else FontWeight.Bold,
    )
}

internal fun Modifier.tile(
    color: Color = Color.White,
    radius: Int = 18,
    shadow: Int = 4,
    stripe: Boolean = false,
    shadowColor: Color = Ink,
): Modifier {
    val shape = RoundedCornerShape(radius.dp)
    return drawBehind {
            val r = radius.dp.toPx()
            val dx = shadow.dp.toPx()
            if (shadow > 0) drawRoundRect(shadowColor, Offset(dx, dx), size, CornerRadius(r, r))
        }
        .clip(shape)
        .background(color)
        .drawBehind {
            if (stripe) {
                val step = 16.dp.toPx()
                var x = -size.height
                while (x < size.width) {
                    drawLine(
                        Color(0xffdce0e7),
                        Offset(x, size.height),
                        Offset(x + size.height, 0f),
                        7.dp.toPx(),
                    )
                    x += step
                }
            }
        }
        .border(2.dp, Ink, shape)
}

@Composable
internal fun Action(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.White,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val bg = if (enabled) color else Color(0xffdce0e7)
    Box(
        modifier
            .heightIn(min = 52.dp)
            .tile(bg, 17, 3, shadowColor = if (bg == Ink) Tomato else Ink)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(10.dp),
        Alignment.Center,
    ) {
        Txt(text, 15, if (bg == Ink) Color.White else if (enabled) Ink else Muted)
    }
}

@Composable
internal fun Pill(text: String, active: Boolean = false, click: () -> Unit) {
    Box(
        Modifier.heightIn(min = 48.dp)
            .tile(if (active) Ink else Color.White, 24, 0)
            .semantics { selected = active }
            .clickable(role = Role.Button, onClick = click)
            .padding(horizontal = 15.dp, vertical = 8.dp),
        Alignment.Center,
    ) {
        Txt(text, 14, if (active) Color.White else Ink)
    }
}

@Composable
internal fun Entry(
    value: String,
    hint: String,
    type: KeyboardType = KeyboardType.Text,
    change: (String) -> Unit,
) {
    BasicTextField(
        value,
        { change(it.take(256)) },
        Modifier.fillMaxWidth()
            .heightIn(min = 50.dp)
            .tile(Color.White, 22, 0)
            .semantics { contentDescription = hint }
            .padding(horizontal = 15.dp, vertical = 12.dp),
        singleLine = true,
        textStyle = LocalTextStyle.current.copy(color = Ink, fontSize = 16.sp),
        keyboardOptions = KeyboardOptions(keyboardType = type),
        decorationBox = { inner ->
            Box(contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) Txt(hint, 15, Muted)
                inner()
            }
        },
    )
}

@Composable
internal fun Sheet(
    modifier: Modifier = Modifier,
    color: Color = Color.White,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier.fillMaxWidth().tile(color).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}

@Composable
internal fun Line(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically, content)
}

@Composable
internal fun Chips(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 4.dp),
        Arrangement.spacedBy(8.dp),
        content = content,
    )
}

@Composable
internal fun Scroll(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(15.dp),
        content = content,
    )
}

@Composable
internal fun Header(title: String, back: () -> Unit) {
    Line {
        Action("←", Modifier.widthIn(min = 48.dp), onClick = back)
        Txt(title, 20, display = true, modifier = Modifier.weight(1f))
    }
}

@Composable
internal fun Bottom(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.background(Ice)) {
        HorizontalDivider(thickness = 2.dp, color = Ink)
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content,
        )
    }
}

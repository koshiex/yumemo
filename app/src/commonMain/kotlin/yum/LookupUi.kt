package yum

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
internal fun LookupChoice(provider: String, choose: (String) -> Unit, back: () -> Unit) {
    Scroll {
        Header("Поиск по коду", back)
        Sheet {
            Txt("Узнать название и срок?", 18, display = true)
            Txt(
                "Для каждой новой упаковки Yumemo отправит полный код маркировки, включая серийный номер, в $provider. Фото и ваш список останутся на телефоне."
            )
            Txt(
                "Если сервис не ответит, можно снять этикетку или ввести дату вручную. Выбор можно изменить в сканере.",
                14,
                Muted,
            )
        }
        Action("Искать по коду", Modifier.fillMaxWidth(), Mint) { choose(provider) }
        Action("Вводить без сети", Modifier.fillMaxWidth()) { choose("") }
    }
}

internal fun LookupState.caption(): String =
    when (this) {
        is LookupState.Loading -> "Ищем данные…"
        LookupState.NoExpiry -> "Сервис не указал срок"
        LookupState.NotFound -> "Товар не найден"
        LookupState.Offline -> "Нет сети"
        LookupState.Unavailable -> "Сервис не ответил"
    }

internal fun Item.lookupCaption(state: LookupState?): String? =
    when {
        state != null -> state.caption()
        online != null && expiry == null && !reviewed -> "Даты расходятся · сверьте с упаковкой"
        online != null && expiry != null -> "${origin()} · до ${expiry!!.printed()}"
        else -> null
    }

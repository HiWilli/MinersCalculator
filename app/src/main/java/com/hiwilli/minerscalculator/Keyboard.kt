package com.hiwilli.minerscalculator

import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController

/** Убрать клавиатуру и снять фокус с поля: ввод завершён. */
@Composable
fun rememberHideKeyboard(): () -> Unit {
    val focus = LocalFocusManager.current
    val kb = LocalSoftwareKeyboardController.current
    return remember(focus, kb) { { kb?.hide(); focus.clearFocus() } }
}

/** Кнопка «Готово»/«Поиск» на клавиатуре убирает клавиатуру. */
@Composable
fun hideKeyboardActions(): KeyboardActions {
    val hide = rememberHideKeyboard()
    return KeyboardActions(onDone = { hide() }, onSearch = { hide() }, onGo = { hide() })
}

/** Пользователь начал листать результаты — ввод завершён, клавиатура уходит. */
@Composable
fun Modifier.hideKeyboardOnScroll(): Modifier {
    val hide = rememberHideKeyboard()
    val conn = remember(hide) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y != 0f) hide()
                return Offset.Zero
            }
        }
    }
    return this.nestedScroll(conn)
}

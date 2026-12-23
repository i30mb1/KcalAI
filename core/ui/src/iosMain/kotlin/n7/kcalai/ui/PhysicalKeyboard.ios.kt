package n7.kcalai.ui

import platform.GameController.GCKeyboard

/** Первый вопрос только запускает поиск клавиатур и отвечает «нет» — спросить надо заранее, а не когда экранная уже ушла. */
actual fun physicalKeyboardConnected(): Boolean = GCKeyboard.coalescedKeyboard != null

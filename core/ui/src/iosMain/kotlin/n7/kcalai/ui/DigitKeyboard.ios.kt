package n7.kcalai.ui

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.text.input.PlatformImeOptions
import platform.UIKit.UIDevice
import platform.UIKit.UIKeyboardTypeNumbersAndPunctuation
import platform.UIKit.UIUserInterfaceIdiomPad

@OptIn(ExperimentalComposeUiApi::class)
actual val digitKeyboard: PlatformImeOptions? by lazy {
    if (UIDevice.currentDevice.userInterfaceIdiom == UIUserInterfaceIdiomPad) {
        PlatformImeOptions { keyboardType(UIKeyboardTypeNumbersAndPunctuation) }
    } else {
        null
    }
}

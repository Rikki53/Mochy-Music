// NavControllerUtils.kt

package com.riki.chordwave.ui.utils

import androidx.navigation.NavController
import com.riki.chordwave.ui.screens.Screens

fun NavController.backToMain() {
    val mainRoutes = Screens.MainScreens.map { it.route }

    while (previousBackStackEntry != null &&
        currentBackStackEntry?.destination?.route !in mainRoutes
    ) {
        popBackStack()
    }
}

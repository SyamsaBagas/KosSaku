package com.bumbuhabang.kossaku.ui

import androidx.annotation.IdRes
import androidx.navigation.NavController
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavOptions
import com.bumbuhabang.kossaku.R

/**
 * Centralized top-level page navigation with subtle directional slide + crossfade transitions,
 * automatically honoring KosSaku & system Reduced Motion settings.
 */
object PageTransitionNavigator {

    private val tabOrder = listOf(
        R.id.nav_dashboard,
        R.id.nav_riwayat,
        R.id.nav_menu,
        R.id.nav_target,
        R.id.nav_brankas
    )

    fun navigateToTab(navController: NavController, @IdRes destinationId: Int) {
        val currentDestId = navController.currentDestination?.id
        if (currentDestId == destinationId) return

        val startDestId = navController.graph.findStartDestination().id
        if (destinationId == startDestId) {
            val popped = navController.popBackStack(startDestId, inclusive = false, saveState = true) ||
                navController.popBackStack(startDestId, inclusive = false)
            if (popped) {
                return
            }
        }

        val reduced = UiMotion.isReducedMotion(navController.context)
        val optionsBuilder = NavOptions.Builder()
            .setLaunchSingleTop(true)
            .setRestoreState(true)
            .setPopUpTo(startDestId, inclusive = false, saveState = true)

        if (!reduced) {
            val currentIndex = tabOrder.indexOf(currentDestId)
            val targetIndex = tabOrder.indexOf(destinationId)
            val movingForward = currentIndex == -1 || targetIndex == -1 || targetIndex >= currentIndex

            val enterAnim = if (movingForward) R.anim.ks_page_enter_right else R.anim.ks_page_enter_left
            val exitAnim = if (movingForward) R.anim.ks_page_exit_left else R.anim.ks_page_exit_right

            optionsBuilder
                .setEnterAnim(enterAnim)
                .setExitAnim(exitAnim)
                .setPopEnterAnim(R.anim.ks_page_enter_left)
                .setPopExitAnim(R.anim.ks_page_exit_right)
        }

        runCatching {
            navController.navigate(destinationId, null, optionsBuilder.build())
        }
    }
}

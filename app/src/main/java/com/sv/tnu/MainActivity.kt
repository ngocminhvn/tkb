package com.sv.tnu

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.view.doOnPreDraw
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.sv.tnu.data.AppDatabase
import com.sv.tnu.data.AuthStore
import com.sv.tnu.notifications.ScheduleReminders
import com.sv.tnu.schools.SchoolRegistry
import com.sv.tnu.ui.LoginScreen
import com.sv.tnu.ui.LoginViewModel
import com.sv.tnu.ui.MainScreen
import com.sv.tnu.ui.TimetableViewModel
import com.sv.tnu.ui.theme.TkbTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val authStore = AuthStore(this)
        // Restore opted-in alarms after the first frame has been drawn.
        window.decorView.doOnPreDraw { view ->
            view.post {
                if (!isDestroyed && authStore.isLoggedIn && (authStore.remindToday || authStore.remindTomorrow)) {
                    ScheduleReminders.syncAll(this)
                }
            }
        }
        val db = AppDatabase.get(this)
        val schoolSession = SchoolRegistry.forId(authStore.schoolId).open(this, authStore, db.tkbDao())
        val repository = schoolSession.repository

        setContent {
            val isDarkMode by authStore.isDarkModeFlow.collectAsState()
            TkbTheme(darkTheme = isDarkMode) {
                val navController = rememberNavController()
                val startDestination = if (authStore.isLoggedIn) "main" else "login"
                NavHost(navController = navController, startDestination = startDestination) {
                    composable("login") {
                        val vm: LoginViewModel = viewModel(
                            factory = vmFactory { LoginViewModel(schoolSession) },
                        )
                        val state by vm.state.collectAsState()
                        LoginScreen(
                            viewModel = vm,
                            state = state,
                            onLoggedIn = {
                                com.sv.tnu.grades.GradeViewModel.resetSessionSync()
                                com.sv.tnu.grades.GradeRepository.clearMemoryCache()
                                navController.navigate("main") {
                                    popUpTo("login") { inclusive = true }
                                }
                            },
                        )
                    }
                    composable("main") {
                        val timetableVm: TimetableViewModel = viewModel(
                            factory = vmFactory { TimetableViewModel(repository, authStore) },
                        )
                        MainScreen(
                            authStore = authStore,
                            repository = repository,
                            timetableViewModel = timetableVm,
                            onLogout = {
                                timetableVm.cancelSyncOnLogout()
                                com.sv.tnu.grades.GradeViewModel.resetSessionSync()
                                com.sv.tnu.grades.GradeRepository.clearMemoryCache()
                                repository.clearAvatar()
                                ScheduleReminders.cancelAll(this@MainActivity)
                                authStore.clear()
                                com.sv.tnu.widget.NextLessonWidgetProvider.requestUpdate(this@MainActivity)
                                navController.navigate("login") {
                                    popUpTo("main") { inclusive = true }
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

@Suppress("UNCHECKED_CAST")
fun <T : ViewModel> vmFactory(create: () -> T): ViewModelProvider.Factory =
    object : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>): T = create() as T
    }

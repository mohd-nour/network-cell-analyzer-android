package com.example.netcellanalyzer

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun App(
    model: RadioModel, onRecord: () -> Unit, onPlan: () -> Unit, onFix: (Problem) -> Unit,
) {
    var page by rememberSaveable { mutableStateOf(Page.RADIO) }
    BackHandler(page != Page.RADIO) { page = Page.RADIO }
    Frame(page, { page = it }) {
        when (page) {
            Page.RADIO -> RadioScreen(model, onFix)
            Page.CELLS -> CellsScreen(model.sims, model.simId, model.problem, model::chooseSim, onFix)
            Page.LOG -> LogScreen(onOpen = { Recorder.open(it); page = Page.SURVEY })
            Page.SURVEY -> SurveyScreen(model, onRecord, onPlan, onFix)
        }
    }
}

/** The radio's body: the page on top, the keys always within reach below it. */
@Composable
fun Frame(page: Page, onPage: (Page) -> Unit, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(Body).windowInsetsPadding(WindowInsets.safeDrawing),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.weight(1f)) { content() }
        Keys(page, onPage, Modifier.widthIn(max = 480.dp).padding(horizontal = 14.dp)
            .padding(top = 4.dp, bottom = 6.dp))
    }
}

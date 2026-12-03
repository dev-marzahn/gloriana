package dev.marzahn.gloriana.logic.template.ejs

import dev.marzahn.gloriana.logic.template.engine.QuickJsScriptEngine
import kotlinx.coroutines.Dispatchers

internal val ejsInTests = EjsRenderer(QuickJsScriptEngine(Dispatchers.Default), ResourceEjsLibrary)

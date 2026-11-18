@file:Suppress("DEPRECATION_ERROR", "DEPRECATION", "UnstableApiUsage")

package com.decomposer.compiler

import org.jetbrains.kotlin.backend.common.extensions.IrGenerationExtension
import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.com.intellij.mock.MockProject
import org.jetbrains.kotlin.com.intellij.openapi.Disposable
import org.jetbrains.kotlin.com.intellij.openapi.components.ComponentManager
import org.jetbrains.kotlin.com.intellij.openapi.extensions.LoadingOrder
import org.jetbrains.kotlin.compiler.plugin.ComponentRegistrar
import org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi
import org.jetbrains.kotlin.config.CommonConfigurationKeys
import org.jetbrains.kotlin.config.CompilerConfiguration

@OptIn(ExperimentalCompilerApi::class)
class DecomposerComponentRegistrar : ComponentRegistrar {
    override val supportsK2: Boolean
        get() = true

    override fun registerProjectComponents(
        project: MockProject,
        configuration: CompilerConfiguration
    ) {
        if (configuration[KEY_ENABLED] == false) return
        val messageCollector = configuration.get(
            CommonConfigurationKeys.MESSAGE_COLLECTOR_KEY, MessageCollector.NONE)
        // Kotlin 2.3's compiler metadata exposes a supertype that is not on the
        // embeddable compiler classpath. Erase the static type before passing the project
        // as the extension's Disposable.
        val componentManager = project as Any as ComponentManager
        val projectDisposable = componentManager as Disposable
        componentManager.extensionArea.getExtensionPoint(IrGenerationExtension.extensionPointName).run {
            registerExtension(
                PreComposeExtension(messageCollector, configuration),
                LoadingOrder.FIRST,
                projectDisposable
            )
            registerExtension(
                PostComposeExtensions(messageCollector, configuration),
                LoadingOrder.LAST,
                projectDisposable
            )
        }
    }

    companion object {
        private const val COMPOSE_PLUGIN_ID = "androidx.compose.compiler.plugins.kotlin"
    }
}

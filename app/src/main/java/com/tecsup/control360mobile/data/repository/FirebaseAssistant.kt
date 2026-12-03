package com.tecsup.control360mobile.data.repository

import com.google.firebase.ai.FirebaseAI
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.content
import com.google.firebase.appcheck.FirebaseAppCheck
import com.tecsup.control360mobile.BuildConfig
import com.tecsup.control360mobile.domain.*
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

internal class FirebaseAssistant(private val store: FirebaseStore) {
    private val modelName = BuildConfig.VENDIA_AI_MODEL
    private val app get() = store.db.app

    suspend fun availability(): AssistantAvailability {
        if (modelName.isEmpty()) return AssistantAvailability(false,
            "Configura Firebase AI Logic con Gemini Developer API y App Check para activar el asistente.")
        return store.access {
            val token = attempt {
                withTimeoutOrNull(15_000L) { FirebaseAppCheck.getInstance(app).getAppCheckToken(false).await() }
            }.getOrNull()
            if (token == null) AssistantAvailability(false,
                "App Check no pudo verificar esta instalación. Revisa la configuración de Play Integrity.")
            else AssistantAvailability(true)
        }
    }

    suspend fun ask(question: String, scope: AiScope, context: List<String>): AssistantAnswer {
        if (modelName.isEmpty()) throw OperationError("Configura Firebase AI Logic para usar Vendia IA.", 503)
        return store.access {
            if (!availability().ready) throw OperationError("App Check debe verificar esta instalación para usar Vendia IA.", 403)
            val text = attempt {
                withTimeoutOrNull(35_000L) {
                    FirebaseAI.getInstance(app, GenerativeBackend.googleAI(), useLimitedUseAppCheckTokens = true)
                        .generativeModel(
                            modelName,
                            systemInstruction = content {
                                text("Responde en español para Vendia. Usa las cifras autorizadas adjuntas. " +
                                    "Si faltan datos para contestar, indícalo. No inventes cifras ni afirmes que realizaste cambios.")
                            },
                        )
                        .generateContent("Área: ${scope.label}\n${context.joinToString("\n")}\nConsulta: ${question.trim().take(1000)}")
                        .text
                }
            }.getOrNull()?.trim()?.takeIf { it.isNotEmpty() }
                ?: throw OperationError("Gemini no devolvió una respuesta. Revisa la configuración y la cuota de Firebase AI Logic.", 503)
            AssistantAnswer(text, modelName)
        }
    }
}

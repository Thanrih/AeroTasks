package app.casinha.data

import androidx.compose.runtime.Immutable

enum class AvatarTone { Blue, Peach, Mint, Lavender }

@Immutable
data class Member(val id: String, val name: String, val tone: AvatarTone) {
    val initials: String get() = name.take(2).uppercase()
}

/** Igual a `tasks.pick_mode` no banco: atribuída a alguém ou livre ("Quem pegar"). */
enum class PickMode { Assigned, Open }

enum class Recurrence { None, Daily, Weekly }

/**
 * Espelha uma linha de `public.tasks`. Regra do banco: `assignedTo == null` é tarefa livre,
 * qualquer que seja o [pickMode].
 */
@Immutable
data class Task(
    val id: String,
    val title: String,
    val pickMode: PickMode,
    val assignedTo: String?,
    val recurrence: Recurrence,
    /** Quando: "Toda terça", "Sábado", "Hoje", "Livre". */
    val schedule: String,
    val done: Boolean = false,
    val completedBy: String? = null,
    val doneNote: String? = null,
    /** Pegou agora (mostra "Você pegou · agora" até sair da tela). */
    val claimedNow: Boolean = false,
    /** Quem criou ou um admin pode excluir (regra do banco). */
    val canDelete: Boolean = false,
) {
    val isFree: Boolean get() = assignedTo == null
}

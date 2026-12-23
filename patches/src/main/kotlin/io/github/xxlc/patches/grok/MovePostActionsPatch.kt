package io.github.xxlc.patches.grok

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.addInstructionsAtControlFlowLabel
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction

private const val OVERFLOW_HELPER = "Lio/github/xxlc/extension/grok/OverflowActionsHelper;"

private object PostOverflowMenuFingerprint : Fingerprint(
    definingClass = GrokNames.POST_MENU,
    name = GrokNames.POST_OVERFLOW_MENU_METHOD,
    isStatic = true,
    returnType = GrokNames.OVERFLOW_CONFIG,
    parameters = listOf(GrokNames.POST_STATE),
    filters = listOf(
        methodCall(definingClass = GrokNames.OVERFLOW_SECTION, name = "<init>"),
        methodCall(definingClass = GrokNames.OVERFLOW_CONFIG, name = "<init>"),
    ),
)

@Suppress("unused")
val movePostActionsPatch = bytecodePatch(
    name = "Move post like and share to overflow menu",
    description = "Move the Like (Heart) and Share buttons out of the primary Imagine post action bar and into the top section of the 3-dots overflow menu. Not tested on a device.",
    default = true,
) {
    compatibleWith(grokCompatibility)
    extendWith("extensions/extension.mpe")

    val enabled by enabledOption(default = true)

    execute {
        if (enabled != true) return@execute

        // Strip enabled Heart (v19) and Share (v24) items right before filled-new-array/range {v19 .. v25},
        // preserving v10, p0 (v26), and the final return-object so Download all and Copy prompt stay order-independent.
        PostMenuFingerprint.method.apply {
            requireRegisterCount(27)
            val arrayIndex = indexOfReference(Opcode.FILLED_NEW_ARRAY_RANGE, "[${GrokNames.MENU_ITEM}")
            val arrayInsn = implementation!!.instructions[arrayIndex] as RegisterRangeInstruction
            check(arrayInsn.startRegister == 19 && arrayInsn.registerCount == 7) {
                "Primary post menu slot range does not match original smali: $this"
            }

            addInstructionsAtControlFlowLabel(
                arrayIndex,
                """
                    const/4 v1, 0x0
                    if-eqz v19, :extract_share
                    move-object/from16 v0, v19
                    iget-boolean v2, v0, ${GrokNames.MENU_ITEM_ENABLED}
                    if-eqz v2, :extract_share
                    iget-object v1, v0, ${GrokNames.MENU_ITEM_ACTION}
                    :extract_share
                    const/4 v2, 0x0
                    if-eqz v24, :record_moved
                    move-object/from16 v0, v24
                    iget-boolean v3, v0, ${GrokNames.MENU_ITEM_ENABLED}
                    if-eqz v3, :record_moved
                    iget-object v2, v0, ${GrokNames.MENU_ITEM_ACTION}
                    :record_moved
                    move-object/from16 v0, p0
                    invoke-static {v0, v1, v2}, $OVERFLOW_HELPER->record(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;)V
                    const/4 v0, 0x0
                    move-object/from16 v19, v0
                    move-object/from16 v24, v0
                """,
            )
        }

        // Prepend a card section containing the moved Heart and Share actions at index 0 of the 3-dots menu list (v1).
        PostOverflowMenuFingerprint.method.apply {
            requireRegisterCount(19)
            val instructions = implementation!!.instructions
            val newConfigIndex = instructions.withIndex().last { (_, instruction) ->
                instruction.opcode == Opcode.NEW_INSTANCE &&
                    (instruction as? ReferenceInstruction)?.reference?.toString() == GrokNames.OVERFLOW_CONFIG
            }.index
            requireRegisters(newConfigIndex, 0)
            check(
                instructions[newConfigIndex + 1].opcode == Opcode.INVOKE_INTERFACE &&
                    (instructions[newConfigIndex + 1] as? ReferenceInstruction)?.reference?.toString() ==
                    "${GrokNames.MEDIA}->f()Z",
            ) {
                "Overflow menu config builder does not match original smali: $this"
            }
            requireRegisters(newConfigIndex + 1, 3)

            addInstructionsAtControlFlowLabel(
                newConfigIndex,
                """
                    move-object/from16 v4, p0
                    invoke-static {v4}, $OVERFLOW_HELPER->hasCached(Ljava/lang/Object;)Z
                    move-result v5
                    if-nez v5, :moved_cached
                    invoke-static {v4}, ${GrokNames.POST_MENU}->${GrokNames.POST_MENU_METHOD}(${GrokNames.POST_STATE})Ljava/util/List;
                    :moved_cached
                    invoke-static {v4}, $OVERFLOW_HELPER->getMovedActions(Ljava/lang/Object;)Ljava/util/List;
                    move-result-object v4
                    if-eqz v4, :skip_moved_section
                    new-instance v5, ${GrokNames.OVERFLOW_SECTION}
                    const/4 v6, 0x0
                    const/4 v7, 0x6
                    invoke-direct {v5, v4, v6, v7}, ${GrokNames.NEW_OVERFLOW_SECTION}
                    invoke-virtual {v1, v6, v5}, Ljava/util/ArrayList;->add(ILjava/lang/Object;)V
                    :skip_moved_section
                    nop
                """,
            )
        }
    }
}

package io.github.xxlc.patches.grok

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.bytecodePatch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction

private const val OBJECT = "Ljava/lang/Object;"

// Media viewer (lightbox) composer: draws the usage chip with the `lightbox` surface.
private object LightboxComposerFingerprint : Fingerprint(
    definingClass = GrokNames.LIGHTBOX_COMPOSER,
    name = GrokNames.LIGHTBOX_COMPOSER_METHOD,
    returnType = "V",
    filters = listOf(methodCall(definingClass = GrokNames.QUOTA_CHIP_CLASS, name = "f")),
)

// Imagine feed composer: keeps its chip and supplies the usage state for the library header.
private object FeedComposerFingerprint : Fingerprint(
    definingClass = GrokNames.FEED_COMPOSER_LAMBDA,
    name = "invoke",
    returnType = OBJECT,
    parameters = listOf(OBJECT, OBJECT, OBJECT),
    filters = listOf(methodCall(definingClass = GrokNames.QUOTA_CHIP_CLASS, name = "f")),
)

// Actions of the library header (the Select/Cancel button), used only by the library screen.
private object LibraryHeaderActionsFingerprint : Fingerprint(
    definingClass = GrokNames.LIBRARY_HEADER_ACTIONS,
    name = GrokNames.LIBRARY_HEADER_ACTIONS_METHOD,
    returnType = OBJECT,
    parameters = listOf(OBJECT, OBJECT, OBJECT, OBJECT, OBJECT),
    filters = listOf(methodCall(definingClass = GrokNames.LIBRARY_SELECT_BUTTON_CLASS, name = "w")),
)

private const val CAPTURE = "Lio/github/xxlc/extension/grok/QuotaChip;->capture(Ljava/lang/Object;Ljava/lang/Object;)V"

@Suppress("unused")
val quotaChipPatch = bytecodePatch(
    name = "Move usage quota chip",
    description = "Show the Imagine usage chip (percent left) in the library header and hide it in the media viewer's prompt bar. The library chip uses the usage state of the last Imagine screen that was shown and does not update until one is shown again. Not tested on a device.",
    default = true,
) {
    compatibleWith(grokCompatibility)
    extendWith("extensions/extension.mpe")

    val enabled by enabledOption(default = true)

    execute {
        if (enabled != true) return@execute

        // Media viewer: capture the usage state, then skip drawing the chip. The surrounding
        // replace group (opened before and closed after the call) stays balanced.
        LightboxComposerFingerprint.method.apply {
            val chipIndex = indexOfReference(Opcode.INVOKE_STATIC_RANGE, GrokNames.QUOTA_CHIP)
            // Arguments v12..v17: v12 = usage state (copy of p5), v14 = event callback (copy of p6).
            requireRegisters(chipIndex, 12, 13, 14, 15, 16, 17)
            replaceInstruction(chipIndex, "invoke-static {v12, v14}, $CAPTURE")
        }

        // Imagine feed: keep the chip, remember its state and callback.
        FeedComposerFingerprint.method.apply {
            val chipIndex = indexOfReference(Opcode.INVOKE_STATIC_RANGE, GrokNames.QUOTA_CHIP)
            // Arguments v2..v7: v2 = usage state, v4 = event callback (both loaded just before).
            requireRegisters(chipIndex, 2, 3, 4, 5, 6, 7)
            addInstruction(chipIndex, "invoke-static {v2, v4}, $CAPTURE")
        }

        // Library header: draw the chip before the Select button, inside its own replace group.
        LibraryHeaderActionsFingerprint.method.apply {
            // .locals 26 plus this and five parameters; v3 = composer, v20..v25 are unused scratch.
            requireRegisterCount(32)
            val activeIndex = indexOfReference(Opcode.IGET_BOOLEAN, GrokNames.LIBRARY_SELECTION_STATE_ACTIVE)
            val before = implementation!!.instructions[activeIndex - 1]
            check(
                before.opcode == Opcode.INVOKE_VIRTUAL &&
                    (before as ReferenceInstruction).reference.toString() == "Ljo/o0;->i0(I)V",
            ) {
                "Library header group start does not match original smali: $this"
            }
            requireRegisters(activeIndex, 13, 0)
            addInstructionsWithLabels(
                activeIndex,
                """
                    invoke-static {}, Lio/github/xxlc/extension/grok/QuotaChip;->state()Ljava/lang/Object;
                    move-result-object v20
                    if-eqz v20, :no_quota_chip
                    const v4, 0x2d5f2530
                    invoke-virtual {v3, v4}, Ljo/o0;->i0(I)V
                    check-cast v20, ${GrokNames.QUOTA_STATE}
                    sget-object v21, ${GrokNames.QUOTA_SURFACE}->b:${GrokNames.QUOTA_SURFACE}
                    invoke-static {}, Lio/github/xxlc/extension/grok/QuotaChip;->events()Ljava/lang/Object;
                    move-result-object v22
                    check-cast v22, Lkotlin/jvm/functions/Function1;
                    sget-object v23, Lzo/m;->a:Lzo/m;
                    move-object/from16 v24, v3
                    const/16 v25, 0x0
                    invoke-static/range {v20 .. v25}, ${GrokNames.QUOTA_CHIP}
                    const/4 v4, 0x0
                    invoke-virtual {v3, v4}, Ljo/o0;->s(Z)V
                    :no_quota_chip
                """,
            )
        }
    }
}

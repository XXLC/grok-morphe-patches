package io.github.xxlc.patches.grok

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction

private object AttachmentKeyframeMenuFingerprint : Fingerprint(
    definingClass = GrokNames.IMAGINE_COMPOSABLES,
    name = GrokNames.ATTACHMENT_KEYFRAME_MENU_METHOD,
    isStatic = true,
    returnType = GrokNames.ATTACHMENT_KEYFRAME_MENU_STATE,
    parameters = listOf(
        GrokNames.KEYFRAME_MARKS,
        GrokNames.ATTACHMENT_ITEM,
        "Ljava/util/List;",
        "Z",
        GrokNames.INTERMEDIATE_FRAME_CONFIG,
        "Lkotlin/jvm/functions/Function2;",
        "Lkotlin/jvm/functions/Function1;",
    ),
    filters = listOf(
        methodCall(
            definingClass = GrokNames.ATTACHMENT_LIST_HELPER,
            name = GrokNames.COUNT_ELIGIBLE_IMAGES_METHOD,
            parameters = listOf("Ljava/util/List;"),
            returnType = "I",
        ),
        methodCall(
            definingClass = GrokNames.ATTACHMENT_KEYFRAME_MENU_STATE,
            name = "<init>",
        ),
    ),
)

private object ForcesR2vFingerprint : Fingerprint(
    definingClass = GrokNames.KEYFRAME_HELPER,
    name = GrokNames.FORCES_R2V_METHOD,
    isStatic = true,
    returnType = "Z",
    parameters = listOf(
        GrokNames.KEYFRAME_MARKS,
        "Ljava/util/List;",
    ),
    filters = listOf(
        methodCall(
            definingClass = GrokNames.ATTACHMENT_LIST_HELPER,
            name = GrokNames.IS_KEYFRAME_CANDIDATE_METHOD,
            parameters = listOf(GrokNames.ATTACHMENT_ITEM),
            returnType = "Z",
        ),
        methodCall(
            definingClass = GrokNames.ATTACHMENT_LIST_HELPER,
            name = GrokNames.COUNT_ELIGIBLE_IMAGES_METHOD,
            parameters = listOf("Ljava/util/List;"),
            returnType = "I",
        ),
    ),
)

private object KeyframeControllerUpdateListFingerprint : Fingerprint(
    definingClass = GrokNames.KEYFRAME_CONTROLLER,
    name = GrokNames.KEYFRAME_UPDATE_LIST_METHOD,
    isStatic = false,
    returnType = "V",
    parameters = listOf("Ljava/util/List;"),
    filters = listOf(
        methodCall(
            definingClass = "Lkotlin/jvm/internal/Intrinsics;",
            name = "areEqual",
        ),
        methodCall(
            definingClass = GrokNames.KEYFRAME_HELPER,
            name = GrokNames.AUTO_FIRST_FRAME_METHOD,
            parameters = listOf(GrokNames.KEYFRAME_MARKS, "Ljava/util/List;", "Z"),
            returnType = GrokNames.KEYFRAME_MARKS,
        ),
    ),
)

private object PostAttachmentSeedFingerprint : Fingerprint(
    definingClass = GrokNames.POST_ATTACHMENT_SEEDER,
    name = GrokNames.POST_ATTACHMENT_SEED_METHOD,
    isStatic = false,
    returnType = "V",
    parameters = listOf(GrokNames.POST_STATE),
    filters = listOf(
        methodCall(definingClass = GrokNames.POST_MENU, name = "T"),
        methodCall(definingClass = GrokNames.POST_ATTACHMENT_REPO, name = "j"),
    ),
)

private object PostVideoModeCollectorFingerprint : Fingerprint(
    definingClass = GrokNames.POST_COLLECTOR,
    name = "emit",
    isStatic = false,
    returnType = "Ljava/lang/Object;",
    parameters = listOf("Ljava/lang/Object;", GrokNames.CONTINUATION),
    filters = listOf(
        methodCall(
            definingClass = GrokNames.KEYFRAME_CONTROLLER,
            name = GrokNames.KEYFRAME_SET_VIDEO_MODE_METHOD,
            parameters = listOf("Z"),
            returnType = "V",
        ),
    ),
)

@Suppress("unused")
val forceMultiMediaImageModesPatch = bytecodePatch(
    name = "Unlock all image modes for single media",
    description = "Always show all multi-media frame and reference modes (First frame, Intermediate frame, Last frame, Loop, Reference) in the 3-dots menu of an attached image in video creation, even when only one image is present. Not tested on a device.",
    default = true,
) {
    compatibleWith(grokCompatibility)
    val enabled by enabledOption(default = true)

    execute {
        if (enabled != true) return@execute

        // 1. Always enable Reference in the 3-dots menu builder even when imageCount == 1.
        AttachmentKeyframeMenuFingerprint.method.apply {
            requireRegisterCount(18)
            val countImagesIndex = indexOfReference(Opcode.INVOKE_STATIC, GrokNames.COUNT_ELIGIBLE_IMAGES)
            check(implementation!!.instructions[countImagesIndex - 1].opcode == Opcode.IF_NEZ) {
                "Single-image Reference gate in Lqb/m;->w0 does not match original smali: $this"
            }
            requireRegisters(countImagesIndex - 1, 14)
            requireRegisters(countImagesIndex, 13)
            addInstruction(0, "const/4 p3, 0x1")
        }

        // 2. Treat 1+ unmarked (Reference) images as R2V so aspect ratio chips unlock and
        //    submission uses the R2V multi-reference pipeline instead of First-frame I2V.
        ForcesR2vFingerprint.method.apply {
            requireRegisterCount(10)
            val candidateIndex = indexOfReference(Opcode.INVOKE_STATIC, GrokNames.IS_KEYFRAME_CANDIDATE)
            val countImagesIndex = indexOfReference(Opcode.INVOKE_STATIC, GrokNames.COUNT_ELIGIBLE_IMAGES)
            requireRegisters(countImagesIndex, 9)

            val emptyMarkedIndex = candidateIndex + 5
            val instructions = implementation!!.instructions
            check(
                (instructions[emptyMarkedIndex] as? ReferenceInstruction)?.reference?.toString() ==
                    "Ljava/util/ArrayList;->isEmpty()Z" &&
                    instructions[emptyMarkedIndex + 1].opcode == Opcode.MOVE_RESULT &&
                    instructions[emptyMarkedIndex + 2].opcode == Opcode.IF_NEZ &&
                    instructions[emptyMarkedIndex + 3].opcode == Opcode.CONST_4,
            ) {
                "Empty-marks branch in Lb80/y0;->o does not match original smali: $this"
            }
            requireRegisters(emptyMarkedIndex, 3)
            requireRegisters(emptyMarkedIndex + 1, 0)
            requireRegisters(emptyMarkedIndex + 2, 0)
            requireRegisters(emptyMarkedIndex + 3, 0)

            addInstructionsWithLabels(
                emptyMarkedIndex + 2,
                """
                    if-eqz v0, :has_marked_items
                    invoke-static {p1}, ${GrokNames.COUNT_ELIGIBLE_IMAGES}
                    move-result v0
                    if-lez v0, :no_images
                    const/4 v0, 0x1
                    return v0
                    :no_images
                    const/4 v0, 0x0
                    return v0
                    :has_marked_items
                    nop
                """,
            )
        }

        // 3. Only auto-initialize a single image to First frame when transitioning from an empty
        //    strip (0 -> 1), preventing 2+ -> 1 deletions from resetting Reference back to First frame.
        KeyframeControllerUpdateListFingerprint.method.apply {
            requireRegisterCount(22)
            val areEqualIndex = indexOfReference(
                Opcode.INVOKE_STATIC,
                "Lkotlin/jvm/internal/Intrinsics;->areEqual(Ljava/lang/Object;Ljava/lang/Object;)Z",
            )
            val autoMarkIndex = indexOfReference(Opcode.INVOKE_STATIC, GrokNames.AUTO_FIRST_FRAME)
            val instructions = implementation!!.instructions
            check(
                instructions[areEqualIndex + 1].opcode == Opcode.MOVE_RESULT &&
                    instructions[areEqualIndex + 2].opcode == Opcode.IF_NEZ &&
                    instructions[areEqualIndex + 3].opcode == Opcode.CONST_4 &&
                    instructions[areEqualIndex + 4].opcode == Opcode.GOTO &&
                    instructions[autoMarkIndex - 1].opcode == Opcode.IF_EQZ,
            ) {
                "Auto-first-frame gate in Lp9/c;->d does not match original smali: $this"
            }
            requireRegisters(areEqualIndex, 11, 3)
            requireRegisters(areEqualIndex + 1, 11)
            requireRegisters(areEqualIndex + 2, 11)
            requireRegisters(areEqualIndex + 3, 11)
            requireRegisters(autoMarkIndex - 1, 11)

            addInstructions(
                areEqualIndex + 4,
                """
                    invoke-interface {v3}, Ljava/util/Set;->isEmpty()Z
                    move-result v11
                """,
            )
        }

        // 4. In Media Viewer Video mode on a single Image post (T(nb) is Ll8/f), seed the viewed
        //    post image into Lv8/d so its thumbnail and 5-mode 3-dots menu appear immediately
        //    without requiring a second attached photo, while leaving Image-edit mode empty.
        PostAttachmentSeedFingerprint.method.apply {
            requireRegisterCount(10)
            val instructions = implementation!!.instructions
            val mediaLookupIndex = indexOfReference(Opcode.INVOKE_STATIC, GrokNames.COMPLETED_MEDIA)
            val applyRepoIndex = indexOfReference(
                Opcode.IGET_OBJECT,
                "${GrokNames.POST_ATTACHMENT_SEEDER}->a:${GrokNames.POST_ATTACHMENT_REPO}",
            )
            val nonVideoEmptyIndex = mediaLookupIndex + 8
            check(
                instructions[nonVideoEmptyIndex - 1].opcode == Opcode.IF_NEZ &&
                    (instructions[nonVideoEmptyIndex] as? ReferenceInstruction)?.reference?.toString() ==
                    "Lkotlin/collections/CollectionsKt;->emptyList()Ljava/util/List;" &&
                    instructions[nonVideoEmptyIndex + 1].opcode == Opcode.MOVE_RESULT_OBJECT &&
                    instructions[nonVideoEmptyIndex + 2].opcode == Opcode.GOTO_16,
            ) {
                "Non-video post seed branch in Leb/h4;->c does not match original smali: $this"
            }
            requireRegisters(nonVideoEmptyIndex + 1, 9)
            requireRegisters(applyRepoIndex, 8, 8)

            addInstructionsWithLabels(
                nonVideoEmptyIndex,
                """
                    iget-object v0, p1, ${GrokNames.POST_STATE}->r:${GrokNames.MEDIA_TYPE_ENUM}
                    sget-object v1, ${GrokNames.MEDIA_TYPE_ENUM}->${GrokNames.MEDIA_TYPE_VIDEO_FIELD}:${GrokNames.MEDIA_TYPE_ENUM}
                    if-ne v0, v1, :not_video_post_seed
                    invoke-static {p1}, ${GrokNames.POST_SEED_MAPPER}->${GrokNames.POST_SEED_MAP_METHOD}(${GrokNames.POST_STATE})Ljava/util/List;
                    move-result-object p1
                    goto/16 :apply_post_seed
                    :not_video_post_seed
                    nop
                """,
                ExternalLabel("apply_post_seed", applyRepoIndex),
            )
        }

        // 5. Re-evaluate single-image seeding whenever Media Viewer toggles between Image and Video mode.
        PostVideoModeCollectorFingerprint.method.apply {
            requireRegisterCount(77)
            val setVideoModeIndex = indexOfReference(
                Opcode.INVOKE_VIRTUAL,
                "${GrokNames.KEYFRAME_CONTROLLER}->${GrokNames.KEYFRAME_SET_VIDEO_MODE_METHOD}(Z)V",
            )
            requireRegisters(setVideoModeIndex - 1, 1, 8)
            requireRegisters(setVideoModeIndex, 1, 0)

            addInstructionsWithLabels(
                setVideoModeIndex + 1,
                """
                    invoke-virtual {v8}, ${GrokNames.CURRENT_POST_STATE}
                    move-result-object v1
                    invoke-static {v1}, ${GrokNames.COMPLETED_MEDIA}
                    move-result-object v2
                    instance-of v2, v2, ${GrokNames.IMAGE_POST}
                    if-eqz v2, :skip_post_seed_sync
                    iget-object v2, v1, ${GrokNames.POST_STATE}->y:Ljava/util/List;
                    invoke-static {v2}, ${GrokNames.HAS_USER_ATTACHMENTS}
                    move-result v2
                    if-nez v2, :skip_post_seed_sync
                    iget-object v2, v8, ${GrokNames.POST_HANDLER}->C:${GrokNames.POST_ATTACHMENT_SEEDER}
                    invoke-virtual {v2, v1}, ${GrokNames.POST_ATTACHMENT_SEEDER}->${GrokNames.POST_ATTACHMENT_SEED_METHOD}(${GrokNames.POST_STATE})V
                    :skip_post_seed_sync
                    nop
                """,
            )
        }
    }
}

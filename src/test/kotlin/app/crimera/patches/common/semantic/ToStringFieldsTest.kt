package app.crimera.patches.common.semantic

import app.morphe.patcher.patch.PatchException
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.immutable.ImmutableClassDef
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction10x
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction11x
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction21c
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction22c
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction35c
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableFieldReference
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableStringReference
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableTypeReference
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class ToStringFieldsTest {
    @Test
    fun `labels resolve when every append is inline`() {
        val code = start("Model(first=") + read(1, "a") + append(1) + text(1, ", second=") + append(1) +
            read(1, "b") + append(1) + finish()

        assertEquals("a", resolve(code, "Model(first="))
        assertEquals("b", resolve(code, ", second="))
        assertNull(resolve(code, ", third="))
    }

    /** X 12.54.4: the label is appended inline and its value inside the helper. */
    @Test
    fun `a label in front of a helper resolves to the value the helper appends first`() {
        val code = splitByHelper()

        assertEquals("a", resolve(code, "Model(first=", helper()))
        assertEquals("b", resolve(code, ", second=", helper()))
        assertEquals("c", resolve(code, ", third=", helper()))
    }

    @Test
    fun `a helper that cannot be followed fails instead of resolving to a later field`() {
        assertFailsWith<PatchException> { resolve(splitByHelper(), "Model(first=") }
    }

    private fun resolve(code: List<Instruction>, label: String, vararg classes: ClassDef): String? {
        val root = method(MODEL, "toString", emptyList(), STRING, AccessFlags.PUBLIC.value, 6, code)
        return ToStringWalk(root, label) { type -> classes.firstOrNull { it.type == type } }
            .fieldAfter(label) { it == label }?.name
    }

    /** `first` is labelled inline; the helper appends its value, the next label, `second`, and the last label. */
    private fun splitByHelper() = start("Model(first=") + read(1, "a") + text(2, ", second=") + read(3, "b") +
        text(4, ", third=") +
        ImmutableInstruction35c(
            Opcode.INVOKE_STATIC, 5, 0, 1, 2, 3, 4,
            ImmutableMethodReference(HELPER, "a", HELPER_PARAMETERS, "V"),
        ) + read(1, "c") + append(1) + finish()

    private fun helper(): ClassDef = ImmutableClassDef(
        HELPER, AccessFlags.PUBLIC.value, OBJECT, null, null, null, null,
        listOf(
            method(
                HELPER, "a", HELPER_PARAMETERS, "V", AccessFlags.PUBLIC.value or AccessFlags.STATIC.value, 5,
                (1..4).flatMap(::append) + ImmutableInstruction10x(Opcode.RETURN_VOID),
            ),
        ),
    )

    private fun method(
        owner: String, name: String, parameters: List<String>, returns: String, flags: Int, registers: Int,
        code: List<Instruction>,
    ): Method = ImmutableMethod(
        owner, name, parameters.map { ImmutableMethodParameter(it, null, null) }, returns, flags, null, null,
        ImmutableMethodImplementation(registers, code, null, null),
    )

    private fun start(label: String): List<Instruction> =
        listOf(ImmutableInstruction21c(Opcode.NEW_INSTANCE, 0, ImmutableTypeReference(STRING_BUILDER))) +
            text(1, label) + builderCall(Opcode.INVOKE_DIRECT, "<init>", listOf(STRING), "V", 1)

    private fun text(register: Int, value: String): List<Instruction> =
        listOf(ImmutableInstruction21c(Opcode.CONST_STRING, register, ImmutableStringReference(value)))

    private fun read(register: Int, field: String): List<Instruction> = listOf(
        ImmutableInstruction22c(Opcode.IGET_OBJECT, register, 5, ImmutableFieldReference(MODEL, field, OBJECT)),
    )

    private fun append(register: Int): List<Instruction> =
        builderCall(Opcode.INVOKE_VIRTUAL, "append", listOf(OBJECT), STRING_BUILDER, register)

    private fun finish(): List<Instruction> =
        listOf(
            ImmutableInstruction35c(
                Opcode.INVOKE_VIRTUAL, 1, 0, 0, 0, 0, 0,
                ImmutableMethodReference(STRING_BUILDER, "toString", emptyList<String>(), STRING),
            ),
            ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT, 0),
            ImmutableInstruction11x(Opcode.RETURN_OBJECT, 0),
        )

    private fun builderCall(opcode: Opcode, name: String, parameters: List<String>, returns: String, argument: Int) =
        listOf(
            ImmutableInstruction35c(
                opcode, 2, 0, argument, 0, 0, 0,
                ImmutableMethodReference(STRING_BUILDER, name, parameters, returns),
            ),
        )

    private companion object {
        const val MODEL = "Lcom/x/Model;"
        const val HELPER = "Lcom/other/Helper;"
        const val OBJECT = "Ljava/lang/Object;"
        const val STRING = "Ljava/lang/String;"
        const val STRING_BUILDER = "Ljava/lang/StringBuilder;"
        val HELPER_PARAMETERS = listOf(STRING_BUILDER, OBJECT, STRING, OBJECT, STRING)
    }
}

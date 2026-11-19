package com.decomposer.compiler

import org.jetbrains.kotlin.backend.common.serialization.DeclarationTable
import org.jetbrains.kotlin.backend.common.serialization.GlobalDeclarationTable
import org.jetbrains.kotlin.backend.common.serialization.IrFileSerializer
import org.jetbrains.kotlin.backend.common.serialization.IrSerializationSettings
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.ir.backend.jvm.serialization.JvmIrMangler
import org.jetbrains.kotlin.ir.declarations.IrAnonymousInitializer
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrEnumEntry
import org.jetbrains.kotlin.ir.declarations.IrField
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrLocalDelegatedProperty
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrTypeParameter
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.symbols.UnsafeDuringIrConstructionAPI
import java.io.ByteArrayOutputStream

/**
 * Kotlin 2.4 removed the JVM-specific IR serializer. This re-creates the small
 * JvmIr.ClassOrFile container used by decomposer on top of the public IR
 * serialization primitives, keeping the annotation payload unchanged.
 */
@OptIn(UnsafeDuringIrConstructionAPI::class)
class JvmIrSerializer(private val configuration: CompilerConfiguration) {
    private val declarationTable = DeclarationTable.Default(GlobalDeclarationTable(JvmIrMangler))

    fun serializeIrFile(irFile: IrFile): ByteArray? {
        val session = Session(configuration, declarationTable)
        val declarations = mutableListOf<ByteArray>()
        declarationTable.inFile(irFile) {
            irFile.declarations.filter(::isSerializableTopLevelDeclaration).forEach { declaration ->
                declarations += session.serializeDeclaration(declaration, irFile).toByteArray()
            }
        }
        if (declarations.isEmpty()) return null
        return session.buildContainer(declarations, irFile)
    }

    fun serializeTopLevelIrClass(irClass: IrClass): ByteArray {
        val session = Session(configuration, declarationTable)
        val file = irClass.parent as IrFile
        val declarations = mutableListOf<ByteArray>()
        declarationTable.inFile(file) {
            declarations += session.serializeDeclaration(irClass, file).toByteArray()
        }
        return session.buildContainer(declarations, file)
    }

    private class Session(
        configuration: CompilerConfiguration,
        declarationTable: DeclarationTable<*>,
    ) : IrFileSerializer(IrSerializationSettings(configuration), declarationTable) {
        fun buildContainer(declarations: List<ByteArray>, file: IrFile): ByteArray {
            val out = ByteArrayOutputStream()
            declarations.forEach { writeLengthDelimited(out, 1, it) }
            protoTypeArray.protoTypes.forEach { writeLengthDelimited(out, 2, it.toByteArray()) }
            protoIdSignatureArray.forEach { writeLengthDelimited(out, 3, it.toByteArray()) }
            protoStringArray.forEach { writeLengthDelimited(out, 4, it.toByteArray(Charsets.UTF_8)) }
            protoBodyArray.forEach { body ->
                val wrapper = ByteArrayOutputStream()
                when (body) {
                    is IrFileSerializer.XStatementOrExpression.XStatement -> {
                        writeLengthDelimited(wrapper, 1, body.toByteArray())
                    }
                    is IrFileSerializer.XStatementOrExpression.XExpression -> {
                        writeLengthDelimited(wrapper, 2, body.toByteArray())
                    }
                }
                writeLengthDelimited(out, 5, wrapper.toByteArray())
            }
            protoDebugInfoArray.forEach { writeLengthDelimited(out, 6, it.toByteArray(Charsets.UTF_8)) }
            writeLengthDelimited(out, 7, file.packageFqName.asString().toByteArray(Charsets.UTF_8))
            protoIrFileEntryArray.forEach { writeLengthDelimited(out, 8, it.toByteArray()) }
            return out.toByteArray()
        }
    }

    private companion object {
        fun isSerializableTopLevelDeclaration(declaration: IrDeclaration): Boolean = when (declaration) {
            // Top-level classes are serialized separately by IrSerializeTransformer.
            is IrClass -> false
            is IrAnonymousInitializer,
            is IrConstructor,
            is IrEnumEntry,
            is IrField,
            is IrLocalDelegatedProperty,
            is IrProperty,
            is IrSimpleFunction,
            is IrTypeParameter,
            is IrValueParameter,
            is IrVariable -> true
            // Kotlin 2.4's IrFileSerializer no longer supports IrTypeAlias, and other
            // declaration kinds were never part of the JVM IR payload.
            else -> false
        }

        fun writeLengthDelimited(out: ByteArrayOutputStream, fieldNumber: Int, bytes: ByteArray) {
            writeVarint(out, (fieldNumber shl 3) or 2)
            writeVarint(out, bytes.size)
            out.write(bytes, 0, bytes.size)
        }

        fun writeVarint(out: ByteArrayOutputStream, value: Int) {
            var current = value
            while (current and -0x80 != 0) {
                out.write((current and 0x7f) or 0x80)
                current = current ushr 7
            }
            out.write(current)
        }
    }
}

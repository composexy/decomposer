package com.decomposer.compiler

import org.jetbrains.kotlin.backend.common.serialization.DeclarationTable
import org.jetbrains.kotlin.backend.common.serialization.GlobalDeclarationTable
import org.jetbrains.kotlin.backend.common.serialization.IdSignatureSerializer
import org.jetbrains.kotlin.backend.common.serialization.IrFileSerializer
import org.jetbrains.kotlin.backend.common.serialization.IrSerializationSettings
import org.jetbrains.kotlin.backend.common.serialization.proto.IdSignature as ProtoIdSignature
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.backend.jvm.serialization.JvmIrMangler
import org.jetbrains.kotlin.ir.declarations.IrAnonymousInitializer
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrEnumEntry
import org.jetbrains.kotlin.ir.declarations.IrField
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrLocalDelegatedProperty
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrTypeParameter
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrMemberAccessExpression
import org.jetbrains.kotlin.ir.expressions.IrReturnableBlock
import org.jetbrains.kotlin.ir.symbols.IrFileSymbol
import org.jetbrains.kotlin.ir.symbols.IrSymbol
import org.jetbrains.kotlin.ir.symbols.UnsafeDuringIrConstructionAPI
import org.jetbrains.kotlin.ir.util.IdSignature
import org.jetbrains.kotlin.ir.util.getShapeOfParameters
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.ir.visitors.acceptVoid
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
            session.collectMemberAccessShapes(irFile)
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
            session.collectMemberAccessShapes(irClass)
        }
        return session.buildContainer(declarations, file)
    }

    private data class ShapeEntry(
        val signatureId: Int,
        val hasDispatchReceiver: Boolean,
        val hasExtensionReceiver: Boolean,
        val contextParameterCount: Int
    )

    private class Session(
        configuration: CompilerConfiguration,
        private val declarationTable: DeclarationTable<*>,
    ) : IrFileSerializer(IrSerializationSettings(configuration), declarationTable) {
        private val shapes = mutableListOf<ShapeEntry>()
        private val shapeSignatureProtos = arrayListOf<ProtoIdSignature>()
        private val shapeSignatureSerializer = IdSignatureSerializer(
            { value ->
                val existing = protoStringArray.indexOf(value)
                if (existing >= 0) existing else {
                    protoStringArray.add(value)
                    protoStringArray.size - 1
                }
            },
            { value ->
                protoDebugInfoMap.getOrPut(value) {
                    protoDebugInfoArray.add(value)
                    protoDebugInfoArray.size - 1
                }
            },
            mutableMapOf(),
            shapeSignatureProtos,
            serializeForKlibAbi_2_3 = false
        )

        fun collectMemberAccessShapes(element: IrElement) {
            element.acceptVoid(object : IrVisitorVoid() {
                override fun visitElement(node: IrElement) {
                    node.acceptChildrenVoid(this)
                }

                override fun visitMemberAccess(expression: IrMemberAccessExpression<*>) {
                    recordShape(expression)
                    super.visitMemberAccess(expression)
                }
            })
        }

        private fun recordShape(expression: IrMemberAccessExpression<*>) {
            val symbol = expression.symbol
            val signatureId = signatureIdOf(symbol) ?: return
            if (shapes.any { it.signatureId == signatureId }) return
            val shape = when (val owner = symbol.owner) {
                is IrFunction -> owner.getShapeOfParameters()
                else -> return
            }
            shapes += ShapeEntry(
                signatureId = signatureId,
                hasDispatchReceiver = shape.hasDispatchReceiver,
                hasExtensionReceiver = shape.hasExtensionReceiver,
                contextParameterCount = shape.contextParameterCount
            )
        }

        private fun signatureIdOf(symbol: IrSymbol): Int? {
            val signature: IdSignature = when {
                !symbol.isBound -> symbol.signature ?: return null
                symbol is IrFileSymbol -> IdSignature.FileSignature(symbol)
                else -> when (val owner = symbol.owner) {
                    is IrDeclaration -> declarationTable.signatureByDeclaration(
                        declaration = owner,
                        compatibleMode = false,
                        recordInSignatureClashDetector = false
                    )
                    is IrReturnableBlock -> declarationTable.signatureByReturnableBlock(owner)
                    else -> return null
                }
            }
            val tempIndex = shapeSignatureSerializer.protoIdSignature(signature)
            val protoBytes = shapeSignatureProtos[tempIndex].toByteArray()
            val index = protoIdSignatureArray.indexOfFirst { it.toByteArray().contentEquals(protoBytes) }
            return index.takeIf { it >= 0 }
        }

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
            shapes.forEach { writeLengthDelimited(out, 9, it.encode()) }
            return out.toByteArray()
        }

        private fun ShapeEntry.encode(): ByteArray {
            val out = ByteArrayOutputStream()
            writeVarint(out, (1 shl 3) or 0)
            writeVarint(out, signatureId)
            writeVarint(out, (2 shl 3) or 0)
            writeVarint(out, if (hasDispatchReceiver) 1 else 0)
            writeVarint(out, (3 shl 3) or 0)
            writeVarint(out, if (hasExtensionReceiver) 1 else 0)
            writeVarint(out, (4 shl 3) or 0)
            writeVarint(out, contextParameterCount)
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

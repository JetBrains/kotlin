/*
 * Copyright 2010-2018 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.codegen;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.kotlin.codegen.state.KotlinTypeMapper;
import org.jetbrains.kotlin.codegen.state.KotlinTypeMapperBase;
import org.jetbrains.kotlin.codegen.state.KotlinTypeMapperKt;
import org.jetbrains.kotlin.ir.declarations.IrClass;
import org.jetbrains.kotlin.ir.declarations.IrValueClassKind;
import org.jetbrains.kotlin.ir.types.IrType;
import org.jetbrains.kotlin.ir.types.IrTypesKt;
import org.jetbrains.kotlin.ir.util.IrTypeErasureUtilsKt;
import org.jetbrains.kotlin.ir.util.IrTypeUtilsKt;
import org.jetbrains.kotlin.load.java.JvmAbi;
import org.jetbrains.kotlin.load.kotlin.TypeMappingMode;
import org.jetbrains.org.objectweb.asm.Label;
import org.jetbrains.org.objectweb.asm.Opcodes;
import org.jetbrains.org.objectweb.asm.Type;
import org.jetbrains.org.objectweb.asm.commons.InstructionAdapter;

import java.util.function.Consumer;

import static org.jetbrains.kotlin.codegen.AsmUtil.*;
import static org.jetbrains.kotlin.resolve.jvm.AsmTypes.*;
import static org.jetbrains.org.objectweb.asm.Opcodes.*;

public abstract class StackValue {

    private static final String NULLABLE_BYTE_TYPE_NAME = "java/lang/Byte";
    private static final String NULLABLE_SHORT_TYPE_NAME = "java/lang/Short";
    private static final String NULLABLE_LONG_TYPE_NAME = "java/lang/Long";

    @NotNull
    public final Type type;
    @Nullable
    public final IrType irType;

    protected StackValue(@NotNull Type type, @Nullable IrType irType) {
        this.type = type;
        this.irType = irType;
    }

    public abstract void put(
            @NotNull Type type, @Nullable IrType irType, @NotNull InstructionAdapter v, @NotNull KotlinTypeMapperBase typeMapper
    );

    public void store(
            @NotNull Type type, @Nullable IrType irType, @NotNull InstructionAdapter v, @NotNull KotlinTypeMapperBase typeMapper
    ) {
        throw new UnsupportedOperationException("Cannot store to value " + this);
    }

    public static StackValue createDefaultValue(@NotNull Type type) {
        switch (type.getSort()) {
            case Type.OBJECT: case Type.ARRAY:
                return new Constant(null, type);
            case Type.BYTE: case Type.SHORT: case Type.INT: case Type.CHAR:
                return new Constant(0, type);
            case Type.BOOLEAN:
                return new Constant(false, type);
            case Type.LONG:
                return new Constant(0L, type);
            case Type.FLOAT:
                return new Constant(0.0f, type);
            case Type.DOUBLE:
                return new Constant(0.0, type);
            default:
                throw new AssertionError("Unsupported type: " + type);
        }
    }

    private static void box(Type type, Type toType, InstructionAdapter v) {
        if (type == Type.INT_TYPE) {
            if (toType.getInternalName().equals(NULLABLE_BYTE_TYPE_NAME)) {
                type = Type.BYTE_TYPE;
            }
            else if (toType.getInternalName().equals(NULLABLE_SHORT_TYPE_NAME)) {
                type = Type.SHORT_TYPE;
            }
            else if (toType.getInternalName().equals(NULLABLE_LONG_TYPE_NAME)) {
                type = Type.LONG_TYPE;
            }
            v.cast(Type.INT_TYPE, type);
        }

        Type boxedType = AsmUtil.boxType(type);
        if (boxedType == type) return;

        v.invokestatic(boxedType.getInternalName(), "valueOf", Type.getMethodDescriptor(boxedType, type), false);
        coerce(boxedType, toType,  v);
    }

    private static void unbox(Type methodOwner, Type type, InstructionAdapter v) {
        assert isPrimitive(type) : "Unboxing should be performed to primitive type, but " + type.getClassName();
        v.invokevirtual(methodOwner.getInternalName(), type.getClassName() + "Value", "()" + type.getDescriptor(), false);
    }

    private static void boxInlineClass(@NotNull IrType irType, @NotNull InstructionAdapter v, @NotNull KotlinTypeMapperBase typeMapper) {
        Type boxed = typeMapper.mapType(irType, TypeMappingMode.CLASS_DECLARATION, null, true);
        Type unboxed = KotlinTypeMapper.mapUnderlyingTypeOfInlineClassType(irType, typeMapper);
        boolean isNullable = typeMapper.getTypeSystem().isNullableType(irType) && !isPrimitive(unboxed);
        boxInlineClass(unboxed, boxed, isNullable, v);
    }

    public static void boxInlineClass(
            @NotNull Type unboxed, @NotNull Type boxed, boolean isNullable, @NotNull InstructionAdapter v
    ) {
        if (isNullable) {
            boxOrUnboxWithNullCheck(v, vv -> invokeBoxMethod(vv, boxed, unboxed));
        } else {
            invokeBoxMethod(v, boxed, unboxed);
        }
    }

    private static void invokeBoxMethod(
            @NotNull InstructionAdapter v,
            @NotNull Type boxedType,
            @NotNull Type underlyingType
    ) {
        v.invokestatic(
                boxedType.getInternalName(),
                KotlinTypeMapper.BOX_JVM_METHOD_NAME,
                Type.getMethodDescriptor(boxedType, underlyingType),
                false
        );
    }

    public static void unboxInlineClass(
            @NotNull Type type,
            @NotNull IrType targetInlineClassType,
            @NotNull InstructionAdapter v,
            @NotNull KotlinTypeMapperBase typeMapper
    ) {
        Type boxed = typeMapper.mapType(targetInlineClassType, TypeMappingMode.CLASS_DECLARATION, null, true);
        Type unboxed = KotlinTypeMapper.mapUnderlyingTypeOfInlineClassType(targetInlineClassType, typeMapper);
        boolean isNullable = typeMapper.getTypeSystem().isNullableType(targetInlineClassType) && !isPrimitive(unboxed);
        unboxInlineClass(type, boxed, unboxed, isNullable, v);
    }

    public static void unboxInlineClass(
            @NotNull Type type, @NotNull Type boxed, @NotNull Type unboxed, boolean isNullable, @NotNull InstructionAdapter v
    ) {
        coerce(type, boxed, v);
        if (isNullable) {
            boxOrUnboxWithNullCheck(v, vv -> invokeUnboxMethod(vv, boxed, unboxed));
        } else {
            invokeUnboxMethod(v, boxed, unboxed);
        }
    }

    private static void invokeUnboxMethod(
            @NotNull InstructionAdapter v,
            @NotNull Type owner,
            @NotNull Type resultType
    ) {
        v.invokevirtual(
                owner.getInternalName(),
                KotlinTypeMapper.UNBOX_JVM_METHOD_NAME,
                "()" + resultType.getDescriptor(),
                false
        );
    }

    private static void boxOrUnboxWithNullCheck(@NotNull InstructionAdapter v, @NotNull Consumer<InstructionAdapter> body) {
        Label lNull = new Label();
        Label lDone = new Label();
        // NB The following piece of code looks sub-optimal (we have a 'null' value on stack and could just keep it there),
        // but it is required, because bytecode verifier doesn't take into account null checks,
        // and sees null-checked value on the top of the stack as a value of the source type (e.g., Ljava/lang/String;),
        // which is not assignable to the expected type (destination type, e.g., LStr;).
        v.dup();
        v.ifnull(lNull);
        body.accept(v);
        v.goTo(lDone);
        v.mark(lNull);
        v.pop();
        v.aconst(null);
        v.mark(lDone);
    }

    public static void coerce(
            @NotNull Type fromType,
            @Nullable IrType fromIrType,
            @NotNull Type toType,
            @Nullable IrType toIrType,
            @NotNull InstructionAdapter v,
            @NotNull KotlinTypeMapperBase typeMapper
    ) {
        fromIrType = eraseIfTypeParameter(fromIrType);
        toIrType = eraseIfTypeParameter(toIrType);
        if (coerceInlineClasses(fromType, fromIrType, toType, toIrType, v, typeMapper)) return;
        coerce(fromType, toType, v);
    }

    public static boolean requiresInlineClassBoxingOrUnboxing(
            @NotNull Type fromType,
            @Nullable IrType fromIrType,
            @NotNull Type toType,
            @Nullable IrType toIrType,
            @NotNull KotlinTypeMapperBase typeMapper
    ) {
        // NB see also coerceInlineClasses below

        if (fromIrType == null || toIrType == null) return false;
        fromIrType = eraseIfTypeParameter(fromIrType);
        toIrType = eraseIfTypeParameter(toIrType);

        boolean isFromTypeInlineClass = isTypeOfInlineClass(fromIrType);
        boolean isToTypeInlineClass = isTypeOfInlineClass(toIrType);

        if (!isFromTypeInlineClass && !isToTypeInlineClass) return false;

        boolean isFromTypeUnboxed = isFromTypeInlineClass && isUnboxedInlineClass(fromIrType, fromType, typeMapper);
        boolean isToTypeUnboxed = isToTypeInlineClass && isUnboxedInlineClass(toIrType, toType, typeMapper);

        if (isFromTypeInlineClass && isToTypeInlineClass) {
            return isFromTypeUnboxed != isToTypeUnboxed;
        }
        else {
            return isFromTypeInlineClass /* && !isToTypeInlineClass */ && isFromTypeUnboxed ||
                   isToTypeInlineClass /* && !isFromTypeInlineClass */ && isToTypeUnboxed;
        }
    }

    private static boolean coerceInlineClasses(
            @NotNull Type fromType,
            @Nullable IrType fromIrType,
            @NotNull Type toType,
            @Nullable IrType toIrType,
            @NotNull InstructionAdapter v,
            @NotNull KotlinTypeMapperBase typeMapper
    ) {
        // NB see also requiresInlineClassBoxingOrUnboxing above

        if (fromIrType == null || toIrType == null) return false;

        boolean isFromTypeInlineClass = isTypeOfInlineClass(fromIrType);
        boolean isToTypeInlineClass = isTypeOfInlineClass(toIrType);

        if (!isFromTypeInlineClass && !isToTypeInlineClass) return false;

        if (fromIrType.equals(toIrType) && fromType.equals(toType)) return true;

        /*
        * Preconditions: one of the types is definitely inline class type and types are not equal
        * Consider the following situations:
        *  - both types are inline class types: we do box/unbox only if they are not both boxed or unboxed
        *  - from type is inline class type: we should do box, because target type can be only "subtype" of inline class type (like Any)
        *  - target type is inline class type: we should do unbox, because from type can come from some 'is' check for object type
        *
        *  "return true" means that types were coerced successfully and usual coercion shouldn't be evaluated
        * */

        if (isFromTypeInlineClass && isToTypeInlineClass) {
            boolean isFromTypeUnboxed = isUnboxedInlineClass(fromIrType, fromType, typeMapper);
            boolean isToTypeUnboxed = isUnboxedInlineClass(toIrType, toType, typeMapper);
            if (isFromTypeUnboxed && !isToTypeUnboxed) {
                boxInlineClass(fromIrType, v, typeMapper);
                return true;
            }
            else if (!isFromTypeUnboxed && isToTypeUnboxed) {
                unboxInlineClass(fromType, toIrType, v, typeMapper);
                return true;
            }
        }
        else if (isFromTypeInlineClass) {
            if (isUnboxedInlineClass(fromIrType, fromType, typeMapper)) {
                boxInlineClass(fromIrType, v, typeMapper);
                return true;
            }
        }
        else { // isToTypeInlineClass is `true`
            if (isUnboxedInlineClass(toIrType, toType, typeMapper)) {
                unboxInlineClass(fromType, toIrType, v, typeMapper);
                return true;
            }
        }

        return false;
    }

    @Nullable
    private static IrType eraseIfTypeParameter(@Nullable IrType type) {
        return type == null ? null : IrTypeErasureUtilsKt.eraseIfTypeParameter(type);
    }

    private static boolean isTypeOfInlineClass(@NotNull IrType type) {
        IrClass irClass = IrTypesKt.getClass(type);
        return irClass != null && irClass.getValueClassKind() instanceof IrValueClassKind.Inline;
    }

    private static boolean isUnboxedInlineClass(
            @NotNull IrType irType, @NotNull Type actualType, @NotNull KotlinTypeMapperBase typeMapper
    ) {
        if (KotlinTypeMapperKt.unboxInlineClassOrNull(irType, false) == null) return false;
        return KotlinTypeMapper.mapUnderlyingTypeOfInlineClassType(irType, typeMapper).equals(actualType);
    }

    public static void coerce(@NotNull Type fromType, @NotNull Type toType, @NotNull InstructionAdapter v) {
        coerce(fromType, toType, v, false);
    }

    public static void coerce(@NotNull Type fromType, @NotNull Type toType, @NotNull InstructionAdapter v, boolean forceSelfCast) {
        if (toType.equals(fromType) && !forceSelfCast) return;

        if (toType.getSort() == Type.VOID) {
            pop(v, fromType);
        }
        else if (fromType.getSort() == Type.VOID) {
            if (toType.equals(UNIT_TYPE) || toType.equals(OBJECT_TYPE)) {
                putUnitInstance(v);
            }
            else {
                pushDefaultValueOnStack(toType, v);
            }
        }
        else if (toType.equals(UNIT_TYPE)) {
            if (fromType.equals(getType(Object.class))) {
                v.checkcast(UNIT_TYPE);
            }
            else if (!fromType.equals(getType(Void.class))) {
                pop(v, fromType);
                putUnitInstance(v);
            }
        }
        else if (toType.getSort() == Type.ARRAY) {
            if (fromType.getSort() != Type.ARRAY) {
                v.checkcast(toType);
            }
            else if (toType.getDimensions() != fromType.getDimensions()) {
                v.checkcast(toType);
            }
            else if (!toType.getElementType().equals(OBJECT_TYPE)) {
                v.checkcast(toType);
            }
        }
        else if (toType.getSort() == Type.OBJECT) {
            if (fromType.getSort() == Type.OBJECT || fromType.getSort() == Type.ARRAY) {
                if (!toType.equals(OBJECT_TYPE)) {
                    v.checkcast(toType);
                }
            }
            else {
                box(fromType, toType, v);
            }
        }
        else if (fromType.getSort() == Type.OBJECT || fromType.getSort() == Type.ARRAY) {
            // here toType is primitive and fromType is reference (object or array)
            Type unboxedType = unboxPrimitiveTypeOrNull(fromType);
            if (unboxedType != null) {
                unbox(fromType, unboxedType, v);
                coerce(unboxedType, toType, v);
            }
            else if (toType.getSort() == Type.BOOLEAN) {
                coerce(fromType, BOOLEAN_WRAPPER_TYPE, v);
                unbox(BOOLEAN_WRAPPER_TYPE, Type.BOOLEAN_TYPE, v);
            }
            else if (toType.getSort() == Type.CHAR) {
                if (fromType.equals(NUMBER_TYPE)) {
                    unbox(NUMBER_TYPE, Type.INT_TYPE, v);
                    v.visitInsn(Opcodes.I2C);
                }
                else {
                    coerce(fromType, CHARACTER_WRAPPER_TYPE, v);
                    unbox(CHARACTER_WRAPPER_TYPE, Type.CHAR_TYPE, v);
                }
            }
            else {
                coerce(fromType, NUMBER_TYPE, v);
                unbox(NUMBER_TYPE, toType, v);
            }
        }
        else {
            v.cast(fromType, toType);
        }
    }

    private static void putUnitInstance(@NotNull InstructionAdapter v) {
        v.visitFieldInsn(GETSTATIC, UNIT_TYPE.getInternalName(), JvmAbi.INSTANCE_FIELD, UNIT_TYPE.getDescriptor());
    }

    public static class Local extends StackValue {
        public final int index;

        public Local(int index, Type type, IrType irType) {
            super(type, irType);

            if (index < 0) {
                throw new IllegalStateException("local variable index must be non-negative");
            }

            this.index = index;
        }

        @Override
        public void put(
                @NotNull Type type, @Nullable IrType irType, @NotNull InstructionAdapter v,
                @NotNull KotlinTypeMapperBase typeMapper
        ) {
            v.load(index, this.type);
            coerce(this.type, this.irType, type, irType, v, typeMapper);
        }

        @Override
        public void store(
                @NotNull Type topOfStackType, @Nullable IrType topOfStackIrType, @NotNull InstructionAdapter v,
                @NotNull KotlinTypeMapperBase typeMapper
        ) {
            coerce(topOfStackType, topOfStackIrType, this.type, this.irType, v, typeMapper);
            v.store(index, this.type);
        }
    }

    public static class OnStack extends StackValue {
        public OnStack(Type type, IrType irType) {
            super(type, irType);
            if (type == Type.VOID_TYPE) {
                throw new IllegalArgumentException("Cannot create OnStack with void type");
            }
        }

        @Override
        public void put(
                @NotNull Type type, @Nullable IrType irType, @NotNull InstructionAdapter v,
                @NotNull KotlinTypeMapperBase typeMapper
        ) {
            coerce(this.type, this.irType, type, irType, v, typeMapper);
        }
    }

    public static class Constant extends StackValue {
        @Nullable
        public final Object value;

        public Constant(@Nullable Object value, Type type) {
            super(type, null);
            this.value = value;
        }

        @Override
        public void put(
                @NotNull Type type, @Nullable IrType irType, @NotNull InstructionAdapter v,
                @NotNull KotlinTypeMapperBase typeMapper
        ) {
            if (value instanceof Integer || value instanceof Byte || value instanceof Short) {
                v.iconst(((Number) value).intValue());
            }
            else if (value instanceof Character) {
                v.iconst(((Character) value).charValue());
            }
            else if (value instanceof Long) {
                v.lconst((Long) value);
            }
            else if (value instanceof Float) {
                v.fconst((Float) value);
            }
            else if (value instanceof Double) {
                v.dconst((Double) value);
            }
            else {
                v.aconst(value);
            }

            if (value != null || AsmUtil.isPrimitive(type)) {
                coerce(this.type, this.irType, type, irType, v, typeMapper);
            }
        }
    }

    public static class Field extends StackValue {
        public final Type owner;
        public final String name;
        @NotNull
        public final StackValue receiver;

        public Field(
                @NotNull Type type,
                @NotNull Type owner,
                @NotNull String name,
                @NotNull StackValue receiver
        ) {
            super(type, null);
            this.owner = owner;
            this.name = name;
            this.receiver = receiver;
        }

        @Override
        public void put(
                @NotNull Type type, @Nullable IrType irType, @NotNull InstructionAdapter v,
                @NotNull KotlinTypeMapperBase typeMapper
        ) {
            receiver.put(receiver.type, receiver.irType, v, typeMapper);
            v.visitFieldInsn(GETFIELD, owner.getInternalName(), name, this.type.getDescriptor());
            coerce(this.type, this.irType, type, irType, v, typeMapper);
        }

        @Override
        public void store(
                @NotNull Type topOfStackType, @Nullable IrType topOfStackIrType, @NotNull InstructionAdapter v,
                @NotNull KotlinTypeMapperBase typeMapper
        ) {
            receiver.put(receiver.type, receiver.irType, v, typeMapper);
            coerce(topOfStackType, topOfStackIrType, this.type, this.irType, v, typeMapper);
            v.visitFieldInsn(PUTFIELD, owner.getInternalName(), name, this.type.getDescriptor());
        }
    }
}

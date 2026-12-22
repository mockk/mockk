package io.mockk.impl.annotations

import java.lang.reflect.InvocationTargetException
import kotlin.reflect.KClass
import kotlin.reflect.KClassifier
import kotlin.reflect.KMutableProperty1
import kotlin.reflect.KProperty
import kotlin.reflect.KProperty1
import kotlin.reflect.KType
import kotlin.reflect.KVisibility
import kotlin.reflect.full.declaredMemberProperties
import kotlin.reflect.full.memberProperties
import kotlin.reflect.full.superclasses
import kotlin.reflect.jvm.isAccessible
import kotlin.reflect.jvm.javaField

internal object InjectionHelpers {
    @Suppress("UNCHECKED_CAST")
    fun KProperty1<*, *>.getAny(obj: Any): Any? {
        try {
            isAccessible = true
        } catch (ex: Throwable) {
            // skip
        }
        return (this.getter as KProperty1.Getter<Any, Any?>)(obj)
    }

    fun KProperty1<*, *>.getAnyIfLateNull(obj: Any): Any? {
        try {
            return getAny(obj)
        } catch (ex: InvocationTargetException) {
            if (isLateinit &&
                ex.cause != null &&
                ex.cause is UninitializedPropertyAccessException
            ) {
                return null
            }
            throw ex
        }
    }

    @Suppress("UNCHECKED_CAST")
    fun KMutableProperty1<*, *>.setAny(
        obj: Any,
        value: Any?,
    ) {
        try {
            isAccessible = true
        } catch (ex: Throwable) {
            // skip
        }
        return (this.setter as KMutableProperty1.Setter<Any, Any?>).invoke(obj, value)
    }

    fun KProperty1<*, *>.setImmutableAny(
        obj: Any,
        value: Any?,
    ) {
        val javaField = this.javaField ?: return
        try {
            javaField.isAccessible = true
        } catch (ex: Throwable) {
            // skip
        }
        javaField.set(obj, value)
    }

    /**
     * Properties of the class and of every superclass.
     *
     * [KClass.memberProperties] hides private properties declared in superclasses, so
     * those are added separately (issue #1214). A private property can not be overridden,
     * so no property is picked up twice.
     */
    fun KClass<*>.allMemberProperties(): List<KProperty1<*, *>> {
        val properties = mutableListOf<KProperty1<*, *>>()
        properties.addAll(memberProperties)
        addPrivateSuperclassProperties(this, properties)
        return properties
    }

    private fun addPrivateSuperclassProperties(
        type: KClass<*>,
        properties: MutableList<KProperty1<*, *>>,
    ) {
        type.superclasses.forEach { superclass ->
            superclass
                .declaredMemberProperties
                .filterTo(properties) { it.visibility == KVisibility.PRIVATE }
            addPrivateSuperclassProperties(superclass, properties)
        }
    }

    fun KProperty<*>.getReturnTypeKClass(): KClass<*>? = returnType.classifier as? KClass<*>

    fun KType.getKClass(): KClass<*>? = classifier as? KClass<*>

    fun KClass<*>.getConstructorParameterTypes(): Set<KType> =
        constructors
            .flatMap { constructor ->
                constructor.parameters.map { it.type }
            }.toSet()

    fun isListType(classifier: KClassifier?): Boolean = classifier == List::class

    fun getListElementType(type: KType): KClass<*>? {
        val typeArg =
            type.arguments
                .firstOrNull()
                ?.type
                ?.classifier
        return typeArg as? KClass<*>
    }
}

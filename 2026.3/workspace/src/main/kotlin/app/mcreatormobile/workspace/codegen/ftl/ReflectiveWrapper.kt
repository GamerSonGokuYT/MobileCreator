package app.mcreatormobile.workspace.codegen.ftl

import freemarker.template.AdapterTemplateModel
import freemarker.template.ObjectWrapper
import freemarker.template.SimpleNumber
import freemarker.template.SimpleScalar
import freemarker.template.TemplateBooleanModel
import freemarker.template.TemplateHashModel
import freemarker.template.TemplateHashModelEx2
import freemarker.template.TemplateMethodModelEx
import freemarker.template.TemplateModel
import freemarker.template.TemplateModelException
import freemarker.template.TemplateModelIterator
import freemarker.template.TemplateNumberModel
import freemarker.template.TemplateScalarModel
import freemarker.template.TemplateSequenceModel
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/** Marks a Java/Kotlin object whose public API the templates may use. */
interface Wrapped { val wrappedObject: Any }

/**
 * FreeMarker object wrapper built only on java.lang.reflect. The stock BeansWrapper depends on
 * java.beans.Introspector, which does not exist on Android, so this app wraps objects itself.
 */
object ReflectiveWrapper : ObjectWrapper {
    override fun wrap(obj: Any?): TemplateModel? = when (obj) {
        null -> null
        is TemplateModel -> obj
        is String -> StringModel(obj)
        is Char -> SimpleScalar(obj.toString())
        is Boolean -> if (obj) TemplateBooleanModel.TRUE else TemplateBooleanModel.FALSE
        is Number -> SimpleNumber(obj)
        is Enum<*> -> BeanModel(obj)
        is Map<*, *> -> MapModel(obj)
        is Collection<*> -> ListModel(obj.toList())
        is Array<*> -> ListModel(obj.toList())
        is Sequence<*> -> ListModel(obj.toList())
        else -> BeanModel(checkExposable(obj))
    }

    /**
     * Templates come from plugins that were not written by the user, so they may only reach this app's own model
     * objects. Reflection entry points (Class, ClassLoader, Method, Process, ...) would let a template run arbitrary
     * code, so anything outside the app's packages is refused instead of being wrapped.
     */
    private fun checkExposable(obj: Any): Any {
        val name = obj.javaClass.name
        if (!name.startsWith("app.mcreatormobile.")) {
            throw TemplateModelException("Template may not access objects of type $name (not part of the generator data model)")
        }
        return obj
    }

    /** Members through which a template could reach reflection; refused on every wrapped object. */
    internal val blockedMembers = setOf("class", "getClass", "classLoader", "getClassLoader", "declaringClass", "wait", "notify", "notifyAll")

    fun unwrap(m: TemplateModel?, target: Class<*>): Any? {
        if (m == null) return null
        if (m is AdapterTemplateModel) return convert(m.getAdaptedObject(Any::class.java), target)
        if (m is Wrapped) return convert(m.wrappedObject, target)
        return when (m) {
            is TemplateBooleanModel -> m.asBoolean
            is TemplateNumberModel -> convert(m.asNumber, target)
            is TemplateScalarModel -> m.asString
            is TemplateSequenceModel -> (0 until m.size()).map { unwrap(m.get(it), Any::class.java) }
            is TemplateHashModelEx2 -> {
                val out = LinkedHashMap<Any?, Any?>()
                val it = m.keyValuePairIterator()
                while (it.hasNext()) { val kv = it.next(); out[unwrap(kv.key, Any::class.java)] = unwrap(kv.value, Any::class.java) }
                out
            }
            else -> throw TemplateModelException("Cannot convert ${m.javaClass.simpleName} to Java")
        }
    }

    private fun convert(v: Any?, target: Class<*>): Any? {
        if (v is Number) return when (target) {
            Int::class.javaPrimitiveType, Int::class.javaObjectType -> v.toInt()
            Long::class.javaPrimitiveType, Long::class.javaObjectType -> v.toLong()
            Double::class.javaPrimitiveType, Double::class.javaObjectType -> v.toDouble()
            Float::class.javaPrimitiveType, Float::class.javaObjectType -> v.toFloat()
            else -> v
        }
        return v
    }
}

/** A list; also answers the Java list calls MCreator's templates make on it (`boxes.get(0)`, `list.size()`, `list.contains(x)`). */
internal class ListModel(private val items: List<Any?>) : TemplateSequenceModel, freemarker.template.TemplateHashModel, Wrapped {
    override fun get(index: Int): TemplateModel? = ReflectiveWrapper.wrap(items.getOrNull(index))
    override fun size() = items.size
    override fun get(key: String?): TemplateModel? = when (key) {
        "get" -> TemplateMethodModelEx { a -> ReflectiveWrapper.wrap(items.getOrNull((ReflectiveWrapper.unwrap(a[0] as? TemplateModel, Any::class.java) as Number).toInt())) }
        "size" -> TemplateMethodModelEx { ReflectiveWrapper.wrap(items.size) }
        "isEmpty" -> TemplateMethodModelEx { ReflectiveWrapper.wrap(items.isEmpty()) }
        "contains" -> TemplateMethodModelEx { a -> ReflectiveWrapper.wrap(ReflectiveWrapper.unwrap(a[0] as? TemplateModel, Any::class.java).let { v -> items.any { it == v || it?.toString() == v?.toString() } }) }
        else -> null
    }
    override fun isEmpty() = false
    override val wrappedObject: Any get() = items
}

internal class MapModel(private val map: Map<*, *>) : TemplateHashModelEx2, Wrapped {
    override fun get(key: String?): TemplateModel? {
        if (map.containsKey(key)) return ReflectiveWrapper.wrap(map[key])
        return when (key) {
            "entrySet" -> TemplateMethodModelEx { ReflectiveWrapper.wrap(map.entries.map { MapEntry(it.key, it.value) }) }
            "keySet" -> TemplateMethodModelEx { ReflectiveWrapper.wrap(map.keys.toList()) }
            "values" -> TemplateMethodModelEx { ReflectiveWrapper.wrap(map.values.toList()) }
            "size" -> TemplateMethodModelEx { ReflectiveWrapper.wrap(map.size) }
            "get" -> TemplateMethodModelEx { a -> ReflectiveWrapper.wrap(map[ReflectiveWrapper.unwrap(a[0] as TemplateModel, Any::class.java)]) }
            "isEmpty" -> TemplateMethodModelEx { ReflectiveWrapper.wrap(map.isEmpty()) }
            "containsKey" -> TemplateMethodModelEx { a -> ReflectiveWrapper.wrap(map.containsKey(ReflectiveWrapper.unwrap(a[0] as TemplateModel, Any::class.java))) }
            else -> null
        }
    }
    override fun isEmpty() = map.isEmpty()
    override fun size() = map.size
    override fun keys(): freemarker.template.TemplateCollectionModel = SeqCollection(map.keys.toList())
    override fun values(): freemarker.template.TemplateCollectionModel = SeqCollection(map.values.toList())
    override fun keyValuePairIterator(): TemplateHashModelEx2.KeyValuePairIterator {
        val it = map.entries.iterator()
        return object : TemplateHashModelEx2.KeyValuePairIterator {
            override fun hasNext() = it.hasNext()
            override fun next(): TemplateHashModelEx2.KeyValuePair {
                val e = it.next()
                return object : TemplateHashModelEx2.KeyValuePair {
                    override fun getKey() = ReflectiveWrapper.wrap(e.key)
                    override fun getValue() = ReflectiveWrapper.wrap(e.value)
                }
            }
        }
    }
    override val wrappedObject: Any get() = map
}

class MapEntry(private val k: Any?, private val v: Any?) {
    fun getKey() = k
    fun getValue() = v
}

internal class SeqCollection(private val items: List<Any?>) : freemarker.template.TemplateCollectionModel {
    override fun iterator(): TemplateModelIterator {
        val it = items.iterator()
        return object : TemplateModelIterator {
            override fun hasNext() = it.hasNext()
            override fun next() = ReflectiveWrapper.wrap(it.next())
        }
    }
}

/** Exposes public fields, getters (getX / isX) and methods of an object to templates. */
internal class BeanModel(override val wrappedObject: Any) : freemarker.template.TemplateHashModel, TemplateScalarModel, AdapterTemplateModel, Wrapped {
    private val cls = wrappedObject.javaClass

    override fun get(key: String): TemplateModel? {
        // GUI templates ask a component for its kind with `component.getClass().getSimpleName()`; that and nothing else is allowed, and only for components
        if (key == "getClass" && (wrappedObject is MGuiComponent || wrappedObject is PropType)) return freemarker.template.TemplateMethodModelEx { ReflectiveWrapper.wrap(ClassName(wrappedObject.javaClass.simpleName)) }
        // templates read a block property both as `prop.property()` and as `prop.property.getArrayData()`
        if (key == "property" && wrappedObject is PropEntry) {
            val target = ReflectiveWrapper.wrap(wrappedObject.property()) as freemarker.template.TemplateHashModel
            return object : freemarker.template.TemplateMethodModelEx, freemarker.template.TemplateHashModel {
                override fun exec(args: MutableList<Any?>?): Any = target
                override fun get(k: String?): TemplateModel? = target.get(k)
                override fun isEmpty() = false
            }
        }
        if (key in ReflectiveWrapper.blockedMembers) throw TemplateModelException("Template may not use \"$key\"")
        val cap = key.replaceFirstChar(Char::uppercaseChar)
        // 1. public field
        runCatching { cls.getField(key) }.getOrNull()?.takeIf { !Modifier.isStatic(it.modifiers) }?.let { return ReflectiveWrapper.wrap(it.get(wrappedObject)) }
        // 2. getter properties
        val sameNameMethod = cls.methods.any { it.name == key && it.parameterCount == 0 && !Modifier.isStatic(it.modifiers) }
        for (name in if (sameNameMethod) emptyList() else listOf("get$cap", "is$cap")) {
            val m = cls.methods.firstOrNull { it.name == name && it.parameterCount == 0 && !Modifier.isStatic(it.modifiers) }
            if (m != null) return ReflectiveWrapper.wrap(invoke(m, emptyArray()))
        }
        // 3. methods
        val methods = cls.methods.filter { it.name == key && !Modifier.isStatic(it.modifiers) }
        if (methods.isNotEmpty()) {
            // Templates use no-arg boolean methods both as `data.hasX()` and as a bare `data.hasX`; serve both forms.
            val flag = methods.firstOrNull { it.parameterCount == 0 && (it.returnType == java.lang.Boolean.TYPE || it.returnType == java.lang.Boolean::class.java) }
            if (flag != null) return BooleanMethodModel(MethodModel(wrappedObject, methods), invoke(flag, emptyArray()) == true)
            return MethodModel(wrappedObject, methods)
        }
        return null
    }

    override fun isEmpty() = false
    override fun getAsString(): String = wrappedObject.toString()
    override fun getAdaptedObject(hint: Class<*>?): Any = wrappedObject

    private fun invoke(m: Method, args: Array<Any?>): Any? = try {
        m.isAccessible = true
        m.invoke(wrappedObject, *args)
    } catch (e: java.lang.reflect.InvocationTargetException) {
        throw TemplateModelException("${cls.simpleName}.${m.name} failed: ${e.targetException}", e.targetException as? Exception)
    }
}

internal class BooleanMethodModel(private val method: MethodModel, private val value: Boolean) : TemplateBooleanModel, TemplateMethodModelEx {
    override fun getAsBoolean() = value
    override fun exec(arguments: MutableList<Any?>): Any? = method.exec(arguments)
}

internal class MethodModel(private val target: Any, private val methods: List<Method>) : TemplateMethodModelEx {
    override fun exec(arguments: MutableList<Any?>): Any? {
        val args = arguments.map { it as? TemplateModel }
        val candidates = methods.filter { it.parameterCount == args.size || (it.isVarArgs && args.size >= it.parameterCount - 1) }
        var last: Exception? = null
        for (m in candidates) {
            try {
                val params = m.parameterTypes
                val converted = if (m.isVarArgs) {
                    val fixed = params.size - 1
                    val rest = java.lang.reflect.Array.newInstance(params.last().componentType, args.size - fixed)
                    for (i in fixed until args.size) java.lang.reflect.Array.set(rest, i - fixed, ReflectiveWrapper.unwrap(args[i], params.last().componentType))
                    Array<Any?>(params.size) { if (it < fixed) ReflectiveWrapper.unwrap(args[it], params[it]) else rest }
                } else Array(args.size) { ReflectiveWrapper.unwrap(args[it], params[it]) }
                m.isAccessible = true
                return ReflectiveWrapper.wrap(m.invoke(target, *converted))
            } catch (e: java.lang.reflect.InvocationTargetException) {
                throw TemplateModelException("${target.javaClass.simpleName}.${m.name} failed: ${e.targetException}", e.targetException as? Exception)
            } catch (e: IllegalArgumentException) { last = e }
        }
        throw TemplateModelException("No method ${methods.first().name} accepting ${args.size} argument(s) on ${target.javaClass.simpleName}", last)
    }
}

/** A string that also answers the Java String methods templates call (`name.equals('x')`, `.startsWith`, ...). */
class StringModel(private val value: String) : TemplateScalarModel, TemplateHashModel, Wrapped {
    override val wrappedObject: Any get() = value
    override fun getAsString(): String = value
    override fun isEmpty(): Boolean = false
    override fun get(key: String?): TemplateModel? = when (key) {
        "equals" -> TemplateMethodModelEx { a -> ReflectiveWrapper.wrap(value == ReflectiveWrapper.unwrap(a.firstOrNull() as? TemplateModel, Any::class.java)?.toString()) }
        "equalsIgnoreCase" -> TemplateMethodModelEx { a -> ReflectiveWrapper.wrap(value.equals(ReflectiveWrapper.unwrap(a.firstOrNull() as? TemplateModel, Any::class.java)?.toString(), true)) }
        "startsWith" -> TemplateMethodModelEx { a -> ReflectiveWrapper.wrap(value.startsWith(arg(a))) }
        "endsWith" -> TemplateMethodModelEx { a -> ReflectiveWrapper.wrap(value.endsWith(arg(a))) }
        "contains" -> TemplateMethodModelEx { a -> ReflectiveWrapper.wrap(value.contains(arg(a))) }
        "length" -> TemplateMethodModelEx { ReflectiveWrapper.wrap(value.length) }
        "isEmpty" -> TemplateMethodModelEx { ReflectiveWrapper.wrap(value.isEmpty()) }
        "isBlank" -> TemplateMethodModelEx { ReflectiveWrapper.wrap(value.isBlank()) }
        "toLowerCase" -> TemplateMethodModelEx { ReflectiveWrapper.wrap(value.lowercase()) }
        "toUpperCase" -> TemplateMethodModelEx { ReflectiveWrapper.wrap(value.uppercase()) }
        "trim" -> TemplateMethodModelEx { ReflectiveWrapper.wrap(value.trim()) }
        "replace" -> TemplateMethodModelEx { a -> ReflectiveWrapper.wrap(value.replace(arg(a, 0), arg(a, 1))) }
        "substring" -> TemplateMethodModelEx { a ->
            val i = a.map { (ReflectiveWrapper.unwrap(it as? TemplateModel, Any::class.java) as Number).toInt() }
            ReflectiveWrapper.wrap(if (i.size > 1) value.substring(i[0], i[1]) else value.substring(i[0]))
        }
        else -> null
    }
    private fun arg(a: List<*>, i: Int = 0) = ReflectiveWrapper.unwrap(a[i] as? TemplateModel, Any::class.java).toString()
}

/** What a template may learn about a component's class: its simple name. */
class ClassName(private val simple: String) { fun getSimpleName() = simple }

/** A list that also compares equal to its text, like the Java lists MCreator's older templates test with `tabs == "[]"`. */
class TabList(private val items: List<String>) : TemplateSequenceModel, freemarker.template.TemplateScalarModel, Wrapped {
    override fun get(index: Int): TemplateModel? = ReflectiveWrapper.wrap(items.getOrNull(index))
    override fun size() = items.size
    override fun getAsString(): String = items.toString()
    override val wrappedObject: Any get() = items
}

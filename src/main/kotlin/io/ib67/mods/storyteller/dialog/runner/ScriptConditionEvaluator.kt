package io.ib67.mods.storyteller.dialog.runner

import io.ib67.mods.storyteller.dialog.Condition
import org.graalvm.polyglot.Context
import org.graalvm.polyglot.Source
import org.graalvm.polyglot.Value
import org.graalvm.polyglot.proxy.ProxyArray
import org.graalvm.polyglot.proxy.ProxyObject

class ConditionEvaluationException(expression: String, cause: Throwable) :
    RuntimeException("Condition expression failed: $expression (${cause.message ?: cause::class.simpleName})", cause)

class ScriptConditionEvaluator : ConditionEvaluator {

    private val contextBuilder = Context.newBuilder("js")
        .allowExperimentalOptions(true)
        .option("engine.WarnInterpreterOnly", "false")

    private var context = lazy(contextBuilder::build)

    private val compiledExpressions = mutableMapOf<String, Value>()

    internal fun reset() {
        compiledExpressions.clear()
        if (context.isInitialized()) context.value.close()
        context = lazy(contextBuilder::build)
    }

    override fun evaluate(variables: Map<String, Any>, condition: Condition): Boolean =
        evaluate(condition.expression, variables)

    fun evaluate(expression: String, variables: Map<String, Any>): Boolean =
        try {
            val function = compiledExpressions.getOrPut(expression) { compile(expression) }
            val scope = ProxyObject.fromMap(variables.mapValues { (_, value) -> toScriptValue(value) })
            val result = function.execute(scope)
            if (!result.isBoolean) {
                throw IllegalArgumentException(
                    "Condition expression must evaluate to a boolean: $expression (result: $result)",
                )
            }
            result.asBoolean()
        } catch (exception: RuntimeException) {
            throw ConditionEvaluationException(expression, exception)
        }

    private fun compile(expression: String): Value {
        val source = Source.newBuilder(
            "js",
            """
            (function () {
              // 代理对象的 has 拦截全部字符串键名以让未写入的状态变量求值为 undefined，这会同时接管内置标识符的查找；
              // 使用无原型的冻结白名单提供 Math、JSON 等共享内置对象，避免暴露 globalThis 或被表达式篡改内置方法。
              var globals = Object.freeze(Object.assign(Object.create(null), {
                Math: Object.freeze(Math),
                JSON: Object.freeze(JSON),
                Number: Number,
                String: String,
                Boolean: Boolean,
                Array: Array,
                Object: Object,
                Date: Date,
                RegExp: RegExp,
                parseInt: parseInt,
                parseFloat: parseFloat,
                isNaN: isNaN,
                isFinite: isFinite,
                NaN: NaN,
                Infinity: Infinity,
                undefined: undefined
              }));
              return function (__storyteller_context) {
                var scope = new Proxy(__storyteller_context, {
                  has: function (target, key) { return typeof key === 'string'; },
                  get: function (target, key) { return key in target ? target[key] : globals[key]; },
                  set: function (target, key) { throw new TypeError('Cannot assign to condition variable: ' + String(key)); }
                });
                with (scope) { return ($expression); }
              };
            })()
            """.trimIndent(),
            "condition:$expression",
        ).buildLiteral()
        return context.value.eval(source)
    }

    private fun toScriptValue(value: Any?): Any? = when (value) {
        null -> null
        is String, is Boolean, is Number -> value
        is Map<*, *> -> ProxyObject.fromMap(
            value.entries.associate { (key, entryValue) -> key.toString() to toScriptValue(entryValue) },
        )
        is Iterable<*> -> ProxyArray.fromList(value.map { toScriptValue(it) })
        is Array<*> -> ProxyArray.fromList(value.map { toScriptValue(it) })
        else -> throw IllegalArgumentException(
            "Unsupported condition variable type: ${value::class.qualifiedName}",
        )
    }
}

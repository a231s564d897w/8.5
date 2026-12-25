import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Small, host-testable reflection helper for inherited and interface default methods. */
public final class MethodResolver {
    private MethodResolver() {}

    public static List<Method> findMethods(Class<?> target, String name,
                                           Class<?> returnType, Class<?>... parameterTypes) {
        if (target == null || name == null || name.isEmpty()) {
            throw new IllegalArgumentException("target and method name are required");
        }
        Set<Class<?>> visited = new LinkedHashSet<>();
        List<Method> matches = new ArrayList<>();
        visit(target, name, returnType, parameterTypes, visited, matches);
        return matches;
    }

    private static void visit(Class<?> type, String name, Class<?> returnType,
                              Class<?>[] parameterTypes, Set<Class<?>> visited,
                              List<Method> matches) {
        if (type == null || type == Object.class || !visited.add(type)) return;

        for (Method method : type.getDeclaredMethods()) {
            if (!name.equals(method.getName())) continue;
            if (returnType != null && method.getReturnType() != returnType) continue;
            if (!sameParameters(method.getParameterTypes(), parameterTypes)) continue;
            matches.add(method);
        }

        // Interface defaults can be inherited without appearing in the concrete class's
        // declared-method list or its superclass declarations.
        for (Class<?> iface : type.getInterfaces()) {
            visit(iface, name, returnType, parameterTypes, visited, matches);
        }
        visit(type.getSuperclass(), name, returnType, parameterTypes, visited, matches);
    }

    private static boolean sameParameters(Class<?>[] actual, Class<?>[] expected) {
        if (actual.length != expected.length) return false;
        for (int i = 0; i < actual.length; i++) {
            if (actual[i] != expected[i]) return false;
        }
        return true;
    }
}

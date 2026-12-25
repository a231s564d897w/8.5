import java.lang.reflect.Method;
import java.util.List;

public final class MethodResolverHostTest {
    private interface ResizeAffordance {
        default boolean isResizeEnabled() { return false; }
    }

    private interface NestedResizeAffordance extends ResizeAffordance {}

    private static class BaseItem implements NestedResizeAffordance {}

    private static final class MultiSimPreferredBar extends BaseItem {}

    private static class ParentWithMethod {
        protected boolean canResize() { return true; }
    }

    private static final class ChildWithInheritedMethod extends ParentWithMethod {}

    public static void main(String[] args) throws Exception {
        List<Method> interfaceMethods = MethodResolver.findMethods(
                MultiSimPreferredBar.class, "isResizeEnabled", boolean.class);
        require(interfaceMethods.size() == 1, "recursive interface lookup should find one default method");
        require(interfaceMethods.get(0).getDeclaringClass() == ResizeAffordance.class,
                "the resolved method should be declared by the inherited interface");
        require(interfaceMethods.get(0).isDefault(), "the resolved interface method should be a default method");

        List<Method> inheritedMethods = MethodResolver.findMethods(
                ChildWithInheritedMethod.class, "canResize", boolean.class);
        require(inheritedMethods.size() == 1, "superclass lookup should find inherited declarations");
        require(inheritedMethods.get(0).getDeclaringClass() == ParentWithMethod.class,
                "the resolved method should preserve its declaring superclass");

        List<Method> missing = MethodResolver.findMethods(
                MultiSimPreferredBar.class, "missing", boolean.class);
        require(missing.isEmpty(), "missing methods should return an empty list");
        System.out.println("MethodResolverHostTest: 3 assertions passed");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}

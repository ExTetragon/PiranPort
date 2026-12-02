package com.lex0v0.piranport.architecture;

import com.lex0v0.piranport.client.ClientRiggingCache;
import com.lex0v0.piranport.util.ModLog;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaFieldAccess;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.IModBusEvent;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static com.tngtech.archunit.base.DescribedPredicate.not;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.equivalentTo;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAnyPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.junit.jupiter.api.Assertions.assertThrows;

// 静态字节码架构守护：在不启动 Minecraft 的前提下验证端隔离、领域边界与日志收口约束。
class PiranPortArchitectureTest {
    private static final String ROOT_PACKAGE = "com.lex0v0.piranport";
    private static JavaClasses mainClasses;

    @BeforeAll
    static void importMainClasses() {
        mainClasses = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                // 自定义 -PbuildOutput=build/<子目录> 时 ArchUnit 默认正则不匹配，显式排除任意输出目录下的 test/gameTest 类。
                .withImportOption(location -> !location.contains("/classes/java/test/")
                        && !location.contains("/classes/java/gameTest/"))
                .importPackages(ROOT_PACKAGE);
    }

    // R1：除 client 包外，任何通用/服务端代码不得依赖 Minecraft 或 NeoForge 客户端类。
    @Test
    void nonClientPackagesShouldNotDependOnMinecraftClient() {
        noClasses()
                .that().resideInAPackage(ROOT_PACKAGE + "..")
                .and().resideOutsideOfPackage("..client..")
                .should().dependOnClassesThat().resideInAnyPackage(
                        "net.minecraft.client..",
                        "net.neoforged.neoforge.client..")
                .because("非客户端代码不得引用客户端专属类，避免专用服务器类加载崩溃")
                .check(mainClasses);
    }

    // R2：除 client 包外，禁止直接依赖自家 client 包（仅放行纯数据缓存 ClientRiggingCache）。
    @Test
    void nonClientPackagesShouldNotDependOnOwnClientExceptCache() {
        noClasses()
                .that().resideInAPackage(ROOT_PACKAGE + "..")
                .and().resideOutsideOfPackage("..client..")
                .should().dependOnClassesThat(
                        resideInAPackage(ROOT_PACKAGE + ".client..")
                                .and(not(equivalentTo(ClientRiggingCache.class))))
                .because("通用与网络层不得直接依赖客户端实现，仅允许访问纯数据缓存 ClientRiggingCache")
                .check(mainClasses);
    }

    // R3：ClientRiggingCache 自身严禁引用客户端渲染或 MC 客户端类，保证 R2 放行在专服绝对安全。
    @Test
    void clientRiggingCacheShouldNotDependOnClientClasses() {
        noClasses()
                .that().haveFullyQualifiedName(ClientRiggingCache.class.getName())
                .should().dependOnClassesThat().resideInAnyPackage(
                        "net.minecraft.client..",
                        "net.neoforged.neoforge.client..")
                .because("ClientRiggingCache 必须保持纯数据结构，避免专用服务器加载客户端依赖")
                .check(mainClasses);
    }

    // R4：domain 领域层不得依赖具体内容物、运行时系统、数据包加载器、界面、事件、网络、注册表、Level 或客户端实现。
    @Test
    void domainPackageShouldNotDependOnGameplayOrClientLayers() {
        noClasses()
                .that().resideInAPackage(ROOT_PACKAGE + ".domain..")
                .should().dependOnClassesThat(
                        resideInAnyPackage(
                                ROOT_PACKAGE + ".content..",
                                ROOT_PACKAGE + ".rigging..",
                                ROOT_PACKAGE + ".data..",
                                ROOT_PACKAGE + ".client..",
                                ROOT_PACKAGE + ".event..",
                                ROOT_PACKAGE + ".network..",
                                ROOT_PACKAGE + ".registry..",
                                "net.minecraft.server.level..")
                                .or(equivalentTo(net.minecraft.world.level.Level.class)))
                .because("domain 跨系统领域模型不得反向依赖内容物、舰装运行态、数据包加载器、Level、网络、事件或界面层")
                .check(mainClasses);
    }

    // R5：除 ModLog 外，禁止业务类自行创建日志器或直接输出标准流。
    @Test
    void loggingShouldGoThroughModLog() {
        noClasses()
                .that().resideInAPackage(ROOT_PACKAGE + "..")
                .and().doNotHaveFullyQualifiedName(ModLog.class.getName())
                .should().dependOnClassesThat().resideInAnyPackage("java.util.logging..")
                .orShould().dependOnClassesThat().haveFullyQualifiedName("org.slf4j.LoggerFactory")
                .orShould().dependOnClassesThat().haveFullyQualifiedName("com.mojang.logging.LogUtils")
                .because("日志输出必须统一经由 util.ModLog 管理")
                .check(mainClasses);

        classes()
                .that().resideInAPackage(ROOT_PACKAGE + "..")
                .and().doNotHaveFullyQualifiedName(ModLog.class.getName())
                .should(noDirectStandardStreams())
                .because("业务类不得直接向 System.out 或 System.err 输出，应统一使用 util.ModLog")
                .check(mainClasses);
    }

    // R6：根包仅保留模组入口 PiranPort 与公共配置 Config。
    @Test
    void rootPackageShouldOnlyContainEntryAndConfig() {
        classes()
                .that().resideInAPackage(ROOT_PACKAGE)
                .and().areTopLevelClasses()
                .should().haveSimpleName("PiranPort")
                .orShould().haveSimpleName("Config")
                .because("根包仅保留模组入口与公共配置，其余类应归入职责子包")
                .check(mainClasses);
    }

    // R7：GeckoLib 依赖严格收口在 client.render 子包内，防止渲染依赖泄漏至服务端或通用层。
    @Test
    void geckolibShouldOnlyBeUsedInClientRenderPackage() {
        noClasses()
                .that().resideInAPackage(ROOT_PACKAGE + "..")
                .and().resideOutsideOfPackage("..client.render..")
                .should().dependOnClassesThat().resideInAPackage("software.bernie.geckolib..")
                .because("GeckoLib 仅允许在 client.render 包中使用，避免污染通用与服务端路径")
                .check(mainClasses);
    }

    // R8：禁止在 @EventBusSubscriber 类中订阅 IModBusEvent，确保兼容 NeoForge 21.1.0–21.1.259+ 全版本（旧版默认仅挂 Game 总线）。
    @Test
    void eventBusSubscribersShouldNotSubscribeToModBusEvents() {
        classes()
                .that().resideInAPackage(ROOT_PACKAGE + "..")
                .and().areAnnotatedWith(EventBusSubscriber.class)
                .should(notSubscribeToModBusEvents())
                .because("Mod 总线事件（IModBusEvent）必须通过 PiranPort / PiranPortClient 构造器显式注册，不能依赖高版本 @EventBusSubscriber 自动分流")
                .check(mainClasses);
    }

    private static ArchCondition<JavaClass> notSubscribeToModBusEvents() {
        return new ArchCondition<>("not have @SubscribeEvent methods taking IModBusEvent") {
            @Override
            public void check(JavaClass clazz, ConditionEvents events) {
                for (JavaMethod method : clazz.getMethods()) {
                    if (!method.isAnnotatedWith(SubscribeEvent.class)) continue;
                    if (method.getRawParameterTypes().isEmpty()) continue;
                    JavaClass eventType = method.getRawParameterTypes().getFirst();
                    if (eventType.isAssignableTo(IModBusEvent.class)) {
                        events.add(SimpleConditionEvent.violated(
                                clazz, clazz.getSimpleName() + "#" + method.getName()
                                        + "(" + eventType.getSimpleName() + ") 在 @EventBusSubscriber 中监听了 IModBusEvent"));
                    }
                }
            }
        };
    }

    // 反例自测：确保自定义标准流检查规则真实生效，不会退化为永远通过的空规则。
    @Test
    void standardStreamRuleDetectsDirectSystemOut() {
        JavaClasses fixture = new ClassFileImporter().importClasses(UnsafeConsoleFixture.class);
        assertThrows(AssertionError.class,
                () -> classes().should(noDirectStandardStreams()).check(fixture));
    }

    private static ArchCondition<JavaClass> noDirectStandardStreams() {
        return new ArchCondition<>("not access System.out or System.err directly") {
            @Override
            public void check(JavaClass clazz, ConditionEvents events) {
                for (JavaFieldAccess access : clazz.getFieldAccessesFromSelf()) {
                    if (access.getTargetOwner().isEquivalentTo(System.class)
                            && ("out".equals(access.getName()) || "err".equals(access.getName()))) {
                        events.add(SimpleConditionEvent.violated(
                                clazz, clazz.getSimpleName() + " 直接访问了 System." + access.getName()));
                    }
                }
            }
        };
    }

    private static final class UnsafeConsoleFixture {
        @SuppressWarnings("unused")
        static void emit() {
            System.out.println("fixture");
        }
    }
}

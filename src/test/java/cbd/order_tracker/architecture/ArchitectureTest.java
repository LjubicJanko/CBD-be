package cbd.order_tracker.architecture;

import cbd.order_tracker.config.TenantContext;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaCodeUnit;
import com.tngtech.archunit.core.domain.JavaField;
import com.tngtech.archunit.core.domain.JavaGenericArrayType;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.domain.JavaMethodCall;
import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.core.domain.JavaParameter;
import com.tngtech.archunit.core.domain.JavaParameterizedType;
import com.tngtech.archunit.core.domain.JavaType;
import com.tngtech.archunit.core.domain.JavaTypeVariable;
import com.tngtech.archunit.core.domain.JavaWildcardType;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Embeddable;
import jakarta.persistence.Entity;
import jakarta.validation.Valid;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;

/**
 * MVC / layering rules for the production code. One section per rule category from the
 * architecture review; a failing rule names the offending class or method.
 */
@AnalyzeClasses(packages = "cbd.order_tracker", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

	private static final String ROOT = "cbd.order_tracker";

	// ---------------------------------------------------------------------------------------
	// 1. Thin controllers: no business logic, security plumbing or tenant-context writes.
	// ---------------------------------------------------------------------------------------

	@ArchTest
	static final ArchRule controllersDependOnServiceInterfacesOnly = noClasses()
			.that().resideInAPackage("..controller..")
			.should().dependOnClassesThat().resideInAnyPackage("..service.impl..", "..repository..")
			.because("controllers delegate to service interfaces; logic and data access live in services");

	@ArchTest
	static final ArchRule controllersDoNotDoSecurityPlumbing = noClasses()
			.that().resideInAPackage("..controller..")
			.should().dependOnClassesThat().belongToAnyOf(
					SecurityContextHolder.class, AuthenticationManager.class, PasswordEncoder.class,
					cbd.order_tracker.service.JwtService.class)
			.because("reading the principal, authenticating and issuing tokens are service concerns");

	@ArchTest
	static final ArchRule controllersDoNotBindTheTenantContext = noClasses()
			.that().resideInAPackage("..controller..")
			.should().callMethod(TenantContext.class, "setTenantId", Long.class)
			.orShould().callMethod(TenantContext.class, "setSuperadmin", boolean.class)
			.orShould().callMethod(TenantContext.class, "setFeatures", Set.class)
			.orShould().callMethod(TenantContext.class, "clear")
			.because("tenant resolution for public endpoints belongs in the service layer");

	// ---------------------------------------------------------------------------------------
	// 2. Layers: controller -> service -> repository, never backwards or skipping.
	// ---------------------------------------------------------------------------------------

	@ArchTest
	static final ArchRule layers = layeredArchitecture()
			.consideringAllDependencies()
			.layer("Controller").definedBy("..controller..")
			.layer("Service").definedBy("..service..")
			.layer("Repository").definedBy("..repository..")
			.layer("Config").definedBy("..config..")
			.whereLayer("Controller").mayNotBeAccessedByAnyLayer()
			.whereLayer("Service").mayOnlyBeAccessedByLayers("Controller", "Service", "Config")
			// Config holds the JWT filter, which loads the tenant and privileges per request.
			.whereLayer("Repository").mayOnlyBeAccessedByLayers("Service", "Config");

	// ---------------------------------------------------------------------------------------
	// 3. The API speaks DTOs: no JPA entities or raw Maps in controller signatures.
	// ---------------------------------------------------------------------------------------

	@ArchTest
	static final ArchRule controllersDoNotExposeEntities = methods()
			.that().areDeclaredInClassesThat().areAnnotatedWith(RestController.class)
			.and().arePublic()
			.should(notUseEntitiesOrMapBodiesInTheirSignature());

	@ArchTest
	static final ArchRule dtosDoNotHoldEntities = classes()
			.that().resideInAPackage(ROOT + ".model.dto..")
			.should(haveNoEntityFields())
			.because("an entity nested in a DTO is still an entity in the API (lazy loading, leaked fields)");

	// ---------------------------------------------------------------------------------------
	// 4. Exceptions are mapped centrally by GlobalExceptionHandler.
	// ---------------------------------------------------------------------------------------

	@ArchTest
	static final ArchRule controllersDoNotCatch = methods()
			.that().areDeclaredInClassesThat().areAnnotatedWith(RestController.class)
			.should(haveNoTryCatchBlocks())
			.because("throw a domain exception and let GlobalExceptionHandler map it");

	@ArchTest
	static final ArchRule noResponseStatusExceptionOutsideTheHandler = noClasses()
			.that().resideOutsideOfPackage("..exceptions..")
			.should().dependOnClassesThat().areAssignableTo(ResponseStatusException.class)
			.because("HTTP status codes are chosen in GlobalExceptionHandler, not by the code that throws");

	@ArchTest
	static final ArchRule exceptionHandlersOnlyInControllerAdvice = methods()
			.that().areAnnotatedWith(ExceptionHandler.class)
			.should().beDeclaredInClassesThat().areAnnotatedWith(RestControllerAdvice.class)
			.because("per-controller @ExceptionHandler methods bypass the shared error format");

	// ---------------------------------------------------------------------------------------
	// 5. Transactions: Spring's annotation, on every service method that writes.
	// ---------------------------------------------------------------------------------------

	@ArchTest
	static final ArchRule onlySpringTransactional = noClasses()
			.should().dependOnClassesThat().haveFullyQualifiedName("jakarta.transaction.Transactional")
			.because("use org.springframework.transaction.annotation.Transactional (readOnly, propagation, rollback rules)");

	@ArchTest
	static final ArchRule writingServiceMethodsAreTransactional = methods()
			.that().areDeclaredInClassesThat().areAnnotatedWith(Service.class)
			.and().arePublic()
			.should(beTransactionalWhenTheyWrite());

	@ArchTest
	static final ArchRule noTransactionBypassedBySelfInvocation = methods()
			.that().areDeclaredInClassesThat().areAnnotatedWith(Service.class)
			.and().arePublic()
			.should(notSelfInvokeATransactionalMethodWithoutBeingTransactional());

	// ---------------------------------------------------------------------------------------
	// 6. Services: interface in `service`, implementation in `service.impl`.
	// ---------------------------------------------------------------------------------------

	@ArchTest
	static final ArchRule serviceRootHoldsOnlyInterfaces = classes()
			.that().resideInAPackage(ROOT + ".service")
			.should().beInterfaces();

	@ArchTest
	static final ArchRule servicesAreImplementationsOfAnInterface = classes()
			.that().areAnnotatedWith(Service.class)
			.should().resideInAPackage(ROOT + ".service.impl")
			.andShould(implementAServiceInterface());

	// ---------------------------------------------------------------------------------------
	// 7. Package structure.
	// ---------------------------------------------------------------------------------------

	@ArchTest
	static final ArchRule modelHoldsOnlyPersistenceTypes = classes()
			.that().resideInAPackage(ROOT + ".model")
			.and().areTopLevelClasses()
			.should().beAnnotatedWith(Entity.class)
			.orShould().beAnnotatedWith(Embeddable.class)
			.orShould().beEnums()
			.orShould().beAssignableTo(AttributeConverter.class)
			.because("DTOs go to model.dto.request / model.dto.response");

	@ArchTest
	static final ArchRule entitiesLiveInModel = classes()
			.that().areAnnotatedWith(Entity.class)
			.should().resideInAPackage(ROOT + ".model");

	@ArchTest
	static final ArchRule dtosAreRequestsOrResponses = classes()
			.that().resideInAPackage(ROOT + ".model.dto..")
			.should().resideInAnyPackage(ROOT + ".model.dto.request", ROOT + ".model.dto.response");

	@ArchTest
	static final ArchRule exceptionsLiveInExceptions = classes()
			.that().areAssignableTo(Throwable.class)
			.should().resideInAPackage(ROOT + ".exceptions");

	@ArchTest
	static final ArchRule controllersLiveInController = classes()
			.that().areAnnotatedWith(RestController.class)
			.should().resideInAPackage(ROOT + ".controller")
			.andShould().haveSimpleNameEndingWith("Controller");

	@ArchTest
	static final ArchRule repositoriesLiveInRepository = classes()
			.that().areAssignableTo(org.springframework.data.repository.Repository.class)
			.should().resideInAPackage(ROOT + ".repository");

	@ArchTest
	static final ArchRule controllerAdviceLivesInExceptions = classes()
			.that().areAnnotatedWith(RestControllerAdvice.class)
			.should().resideInAPackage(ROOT + ".exceptions");

	// ---------------------------------------------------------------------------------------
	// 8. Validation: every request body is validated.
	// ---------------------------------------------------------------------------------------

	@ArchTest
	static final ArchRule requestBodiesAreValidated = methods()
			.that().areDeclaredInClassesThat().areAnnotatedWith(RestController.class)
			.should(validateEveryRequestBody());

	// =======================================================================================
	// Custom conditions
	// =======================================================================================

	/** Spring Data methods that change data. */
	private static final Pattern REPOSITORY_WRITE = Pattern.compile("^(save|delete|update|insert|remove).*");

	private static ArchCondition<JavaMethod> notUseEntitiesOrMapBodiesInTheirSignature() {
		return new ArchCondition<>("not take or return JPA entities, nor take a Map request body") {
			@Override
			public void check(JavaMethod method, ConditionEvents events) {
				for (JavaClass type : rawTypesOf(method.getReturnType())) {
					if (type.isAnnotatedWith(Entity.class)) {
						events.add(SimpleConditionEvent.violated(method,
								method.getFullName() + " returns entity " + type.getSimpleName()));
					}
				}
				for (JavaParameter parameter : method.getParameters()) {
					for (JavaClass type : rawTypesOf(parameter.getType())) {
						if (type.isAnnotatedWith(Entity.class)) {
							events.add(SimpleConditionEvent.violated(method,
									method.getFullName() + " takes entity " + type.getSimpleName()));
						}
					}
					if (parameter.isAnnotatedWith(RequestBody.class)
							&& parameter.getRawType().isAssignableTo(Map.class)) {
						events.add(SimpleConditionEvent.violated(method,
								method.getFullName() + " takes a Map request body; use a request DTO"));
					}
				}
			}
		};
	}

	private static ArchCondition<JavaClass> haveNoEntityFields() {
		return new ArchCondition<>("have no fields of JPA entity types") {
			@Override
			public void check(JavaClass javaClass, ConditionEvents events) {
				for (JavaField field : javaClass.getFields()) {
					for (JavaClass type : rawTypesOf(field.getType())) {
						if (type.isAnnotatedWith(Entity.class)) {
							events.add(SimpleConditionEvent.violated(field,
									field.getFullName() + " holds entity " + type.getSimpleName()));
						}
					}
				}
			}
		};
	}

	private static ArchCondition<JavaMethod> haveNoTryCatchBlocks() {
		return new ArchCondition<>("have no try/catch blocks") {
			@Override
			public void check(JavaMethod method, ConditionEvents events) {
				if (!method.getTryCatchBlocks().isEmpty()) {
					events.add(SimpleConditionEvent.violated(method, method.getFullName() + " contains a try/catch block"));
				}
			}
		};
	}

	private static ArchCondition<JavaMethod> beTransactionalWhenTheyWrite() {
		return new ArchCondition<>("be @Transactional when they write through a repository") {
			@Override
			public void check(JavaMethod method, ConditionEvents events) {
				if (isTransactional(method)) {
					return;
				}
				for (JavaCodeUnit unit : reachableInSameClass(method)) {
					for (JavaMethodCall call : unit.getMethodCallsFromSelf()) {
						JavaClass owner = call.getTargetOwner();
						if (owner.getPackageName().startsWith(ROOT + ".repository")
								&& REPOSITORY_WRITE.matcher(call.getName()).matches()) {
							events.add(SimpleConditionEvent.violated(method, method.getFullName()
									+ " writes via " + owner.getSimpleName() + "." + call.getName()
									+ " but is not @Transactional"));
							return;
						}
					}
				}
			}
		};
	}

	private static ArchCondition<JavaMethod> notSelfInvokeATransactionalMethodWithoutBeingTransactional() {
		return new ArchCondition<>("not call a @Transactional method of their own class unless they are @Transactional too") {
			@Override
			public void check(JavaMethod method, ConditionEvents events) {
				if (isTransactional(method)) {
					return;
				}
				for (JavaMethodCall call : method.getMethodCallsFromSelf()) {
					if (!call.getTargetOwner().equals(method.getOwner())) {
						continue;
					}
					call.getTarget().resolveMember().ifPresent(target -> {
						if (target.isAnnotatedWith(Transactional.class)) {
							events.add(SimpleConditionEvent.violated(method, method.getFullName()
									+ " calls @Transactional " + target.getName()
									+ " on this (bypassing the proxy) without being @Transactional itself"));
						}
					});
				}
			}
		};
	}

	private static ArchCondition<JavaClass> implementAServiceInterface() {
		return new ArchCondition<>("implement an interface from the service package or Spring Security") {
			@Override
			public void check(JavaClass javaClass, ConditionEvents events) {
				boolean ok = javaClass.getAllRawInterfaces().stream().anyMatch(i ->
						i.getPackageName().equals(ROOT + ".service") || i.isEquivalentTo(UserDetailsService.class));
				if (!ok) {
					events.add(SimpleConditionEvent.violated(javaClass,
							javaClass.getName() + " does not implement a service interface"));
				}
			}
		};
	}

	private static ArchCondition<JavaMethod> validateEveryRequestBody() {
		return new ArchCondition<>("annotate every @RequestBody parameter with @Valid") {
			@Override
			public void check(JavaMethod method, ConditionEvents events) {
				for (JavaParameter parameter : method.getParameters()) {
					if (parameter.isAnnotatedWith(RequestBody.class)
							&& !parameter.isAnnotatedWith(Valid.class)
							&& !parameter.isAnnotatedWith(Validated.class)) {
						events.add(SimpleConditionEvent.violated(method, method.getFullName()
								+ " has a @RequestBody parameter without @Valid"));
					}
				}
			}
		};
	}

	// =======================================================================================
	// Helpers
	// =======================================================================================

	private static boolean isTransactional(JavaMethod method) {
		return method.isAnnotatedWith(Transactional.class) || method.getOwner().isAnnotatedWith(Transactional.class);
	}

	/**
	 * The method plus every method of its own class it reaches by direct calls or through the
	 * lambdas it declares (javac names those {@code lambda$<method>$<n>}): the code that runs
	 * inside its transaction, or without one.
	 */
	private static Set<JavaCodeUnit> reachableInSameClass(JavaMethod start) {
		JavaClass owner = start.getOwner();
		Set<JavaCodeUnit> seen = new LinkedHashSet<>();
		Deque<JavaCodeUnit> todo = new ArrayDeque<>();
		todo.add(start);
		while (!todo.isEmpty()) {
			JavaCodeUnit unit = todo.poll();
			if (!seen.add(unit)) {
				continue;
			}
			for (JavaMethodCall call : unit.getMethodCallsFromSelf()) {
				if (call.getTargetOwner().equals(owner)) {
					call.getTarget().resolveMember().ifPresent(todo::add);
				}
			}
			String lambdaPrefix = "lambda$" + unit.getName() + "$";
			for (JavaMethod candidate : owner.getMethods()) {
				if (candidate.getName().startsWith(lambdaPrefix) && candidate.getModifiers().contains(JavaModifier.SYNTHETIC)) {
					todo.add(candidate);
				}
			}
		}
		return seen;
	}

	/** Every class named by a type, including generic arguments (ResponseEntity<List<Payment>> -> all three). */
	private static Set<JavaClass> rawTypesOf(JavaType type) {
		Set<JavaClass> result = new HashSet<>();
		collect(type, result, new HashSet<>());
		return result;
	}

	private static void collect(JavaType type, Set<JavaClass> into, Set<JavaType> seen) {
		if (!seen.add(type)) {
			return;
		}
		if (type instanceof JavaParameterizedType parameterized) {
			into.add(parameterized.toErasure());
			parameterized.getActualTypeArguments().forEach(arg -> collect(arg, into, seen));
		} else if (type instanceof JavaWildcardType wildcard) {
			wildcard.getUpperBounds().forEach(bound -> collect(bound, into, seen));
			wildcard.getLowerBounds().forEach(bound -> collect(bound, into, seen));
		} else if (type instanceof JavaTypeVariable<?> variable) {
			variable.getUpperBounds().forEach(bound -> collect(bound, into, seen));
		} else if (type instanceof JavaGenericArrayType array) {
			collect(array.getComponentType(), into, seen);
		} else if (type instanceof JavaClass javaClass) {
			into.add(javaClass.isArray() ? javaClass.getBaseComponentType() : javaClass);
		}
	}
}

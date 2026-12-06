package cbd.order_tracker.service.impl;

import cbd.order_tracker.config.TenantContext;
import cbd.order_tracker.model.Banner;
import cbd.order_tracker.model.BannerPlacement;
import cbd.order_tracker.model.Tenant;
import cbd.order_tracker.model.dto.request.BannerReqDto;
import cbd.order_tracker.model.dto.response.BannerResDto;
import cbd.order_tracker.model.enums.PageType;
import cbd.order_tracker.repository.BannerPlacementRepository;
import cbd.order_tracker.repository.BannerRepository;
import cbd.order_tracker.repository.TenantRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.access.AccessDeniedException;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Multilingual banner notices: optional English title/text stored on the banner (blank -> null,
 * otherwise trimmed; Serbian title/text stored as sent) and returned on every banner response.
 */
class BannerServiceImplMultilingualTest {

	private static final Long TENANT_ID = 1L;

	private BannerRepository bannerRepository;
	private BannerPlacementRepository placementRepository;
	private TenantRepository tenantRepository;
	private BannerServiceImpl service;
	private Tenant tenant;
	private final List<Banner> saved = new ArrayList<>();

	@BeforeEach
	void setup() {
		bannerRepository = mock(BannerRepository.class);
		placementRepository = mock(BannerPlacementRepository.class);
		tenantRepository = mock(TenantRepository.class);
		service = new BannerServiceImpl(bannerRepository, placementRepository, tenantRepository);
		tenant = tenant(TENANT_ID, "acme");
		TenantContext.setSuperadmin(false);
		TenantContext.setTenantId(TENANT_ID);
		when(tenantRepository.findById(TENANT_ID)).thenReturn(Optional.of(tenant));
		when(tenantRepository.findBySlug("acme")).thenReturn(Optional.of(tenant));
		when(bannerRepository.save(any(Banner.class))).thenAnswer(i -> {
			saved.add(i.getArgument(0));
			return i.getArgument(0);
		});
	}

	@AfterEach
	void cleanup() {
		TenantContext.clear();
	}

	// ---------------------------------------------------------------- fixtures

	private static Tenant tenant(Long id, String slug) {
		Tenant t = new Tenant(slug, slug);
		t.setId(id);
		return t;
	}

	private static BannerReqDto request(String title, String text, String titleEn, String textEn) {
		BannerReqDto dto = new BannerReqDto();
		dto.setTitle(title);
		dto.setText(text);
		dto.setTitleEn(titleEn);
		dto.setTextEn(textEn);
		return dto;
	}

	private Banner storedBanner(Long id, Tenant owner, String title, String text, String titleEn, String textEn) {
		Banner b = new Banner();
		b.setId(id);
		b.setTenant(owner);
		b.setTitle(title);
		b.setText(text);
		b.setTitleEn(titleEn);
		b.setTextEn(textEn);
		when(bannerRepository.findById(id)).thenReturn(Optional.of(b));
		return b;
	}

	private static BannerPlacement publishedOn(Banner banner, PageType page) {
		BannerPlacement p = BannerPlacement.builder().banner(banner).page(page).active(true).build();
		banner.getPlacements().add(p);
		return p;
	}

	private Banner lastSaved() {
		assertThat(saved).isNotEmpty();
		return saved.get(saved.size() - 1);
	}

	// ---------------------------------------------------------------- create

	@Test
	void createABannerWithEnglishTitleAndText() {
		BannerResDto res = service.createBanner(request("Obaveštenje", "Radimo do 18h", "Notice", "We are open until 6pm"));

		assertThat(res.getTitleEn()).isEqualTo("Notice");
		assertThat(res.getTextEn()).isEqualTo("We are open until 6pm");
		Banner stored = lastSaved();
		assertThat(stored.getTitleEn()).isEqualTo("Notice");
		assertThat(stored.getTextEn()).isEqualTo("We are open until 6pm");
		assertThat(stored.getTenant()).isSameAs(tenant);
	}

	@Test
	void createABannerWithoutEnglishFieldsReturnsNulls() {
		BannerResDto res = service.createBanner(request("Obaveštenje", "Radimo do 18h", null, null));

		assertThat(res.getTitle()).isEqualTo("Obaveštenje");
		assertThat(res.getText()).isEqualTo("Radimo do 18h");
		assertThat(res.getTitleEn()).isNull();
		assertThat(res.getTextEn()).isNull();
		assertThat(lastSaved().getTitleEn()).isNull();
		assertThat(lastSaved().getTextEn()).isNull();
	}

	@ParameterizedTest
	@ValueSource(strings = {"", "   ", "\t\n "})
	void blankEnglishFieldsAreStoredAsNull(String blank) {
		BannerResDto res = service.createBanner(request("T", "X", blank, blank));

		assertThat(res.getTitleEn()).isNull();
		assertThat(res.getTextEn()).isNull();
		assertThat(lastSaved().getTitleEn()).isNull();
		assertThat(lastSaved().getTextEn()).isNull();
	}

	@Test
	void englishValuesAreTrimmed() {
		BannerResDto res = service.createBanner(request("T", "X", "  Notice  ", "\n Open until 6pm \t"));

		assertThat(res.getTitleEn()).isEqualTo("Notice");
		assertThat(res.getTextEn()).isEqualTo("Open until 6pm");
		assertThat(lastSaved().getTitleEn()).isEqualTo("Notice");
		assertThat(lastSaved().getTextEn()).isEqualTo("Open until 6pm");
	}

	@Test
	void serbianTitleAndTextAreStoredAsSent() {
		BannerResDto res = service.createBanner(request("  Obaveštenje  ", "  Tekst  ", null, null));

		assertThat(res.getTitle()).isEqualTo("  Obaveštenje  ");
		assertThat(res.getText()).isEqualTo("  Tekst  ");
		assertThat(lastSaved().getTitle()).isEqualTo("  Obaveštenje  ");
		assertThat(lastSaved().getText()).isEqualTo("  Tekst  ");
	}

	@Test
	void serbianBlankTitleAndTextAreNotTurnedIntoNull() {
		BannerResDto res = service.createBanner(request("   ", "", null, null));

		assertThat(res.getTitle()).isEqualTo("   ");
		assertThat(res.getText()).isEmpty();
	}

	@Test
	void valuesExactlyAtTheLimitAreStoredInFull() {
		String title = "t".repeat(255);
		String text = "x".repeat(1000);

		service.createBanner(request(title, text, title, text));

		Banner stored = lastSaved();
		assertThat(stored.getTitle()).isEqualTo(title);
		assertThat(stored.getText()).isEqualTo(text);
		assertThat(stored.getTitleEn()).isEqualTo(title);
		assertThat(stored.getTextEn()).isEqualTo(text);
	}

	// ---------------------------------------------------------------- edit

	@Test
	void editAddsEnglishTextToAnExistingBanner() {
		storedBanner(1L, tenant, "Obaveštenje", "Tekst", null, null);

		BannerResDto res = service.editBanner(1L, request("Obaveštenje", "Tekst", "Notice", "Text"));

		assertThat(res.getTitleEn()).isEqualTo("Notice");
		assertThat(res.getTextEn()).isEqualTo("Text");
		assertThat(lastSaved().getId()).isEqualTo(1L);
		assertThat(lastSaved().getTitleEn()).isEqualTo("Notice");
		assertThat(lastSaved().getTextEn()).isEqualTo("Text");
	}

	@Test
	void editTrimsEnglishValues() {
		storedBanner(1L, tenant, "T", "X", null, null);

		BannerResDto res = service.editBanner(1L, request("T", "X", " Notice ", "\tText\n"));

		assertThat(res.getTitleEn()).isEqualTo("Notice");
		assertThat(res.getTextEn()).isEqualTo("Text");
	}

	@Test
	void editWithBlankEnglishFieldsClearsThem() {
		storedBanner(1L, tenant, "T", "X", "Notice", "Text");

		BannerResDto res = service.editBanner(1L, request("T", "X", "", "  "));

		assertThat(res.getTitleEn()).isNull();
		assertThat(res.getTextEn()).isNull();
		assertThat(lastSaved().getTitleEn()).isNull();
		assertThat(lastSaved().getTextEn()).isNull();
	}

	@Test
	void editWithNullOrMissingEnglishFieldsClearsThem() {
		storedBanner(1L, tenant, "T", "X", "Notice", "Text");

		BannerResDto res = service.editBanner(1L, request("T", "X", null, null));

		assertThat(res.getTitleEn()).isNull();
		assertThat(res.getTextEn()).isNull();
		assertThat(lastSaved().getTitleEn()).isNull();
		assertThat(lastSaved().getTextEn()).isNull();
	}

	@Test
	void editStoresSerbianTitleAndTextAsSent() {
		storedBanner(1L, tenant, "T", "X", null, null);

		BannerResDto res = service.editBanner(1L, request("  Novo  ", "  ", null, null));

		assertThat(res.getTitle()).isEqualTo("  Novo  ");
		assertThat(res.getText()).isEqualTo("  ");
	}

	@Test
	void anotherTenantsBannerCannotBeEdited() {
		Banner foreign = storedBanner(9L, tenant(2L, "other"), "T", "X", "Notice", "Text");

		assertThatThrownBy(() -> service.editBanner(9L, request("T", "X", "Hacked", null)))
				.isInstanceOf(AccessDeniedException.class);

		verify(bannerRepository, never()).save(any());
		assertThat(foreign.getTitleEn()).isEqualTo("Notice");
		assertThat(foreign.getTextEn()).isEqualTo("Text");
	}

	// ---------------------------------------------------------------- read / publish

	@Test
	void publicActiveBannerExposesEnglishFields() {
		Banner b = storedBanner(1L, tenant, "T", "X", "Notice", "Text");
		when(placementRepository.findAllByActiveTrueWithBanner(TENANT_ID)).thenReturn(List.of(publishedOn(b, PageType.HOME)));

		BannerResDto res = service.getActiveBanner("acme");

		assertThat(res.getTitleEn()).isEqualTo("Notice");
		assertThat(res.getTextEn()).isEqualTo("Text");
		assertThat(res.getActivePages()).containsExactly(PageType.HOME);
	}

	@Test
	void getAllAndPublishedIncludeEnglishFields() {
		Banner one = storedBanner(1L, tenant, "T1", "X1", "Notice", "Text");
		publishedOn(one, PageType.HOME);
		Banner two = storedBanner(2L, tenant, "T2", "X2", null, null);
		when(bannerRepository.findAllWithPlacements(TENANT_ID)).thenReturn(List.of(one, two));
		when(bannerRepository.findByPlacements_ActiveTrue(TENANT_ID)).thenReturn(List.of(one));

		List<BannerResDto> all = service.getAll();

		assertThat(all.get(0).getTitleEn()).isEqualTo("Notice");
		assertThat(all.get(0).getTextEn()).isEqualTo("Text");
		assertThat(all.get(1).getTitleEn()).isNull();
		assertThat(all.get(1).getTextEn()).isNull();

		BannerResDto published = service.getPublished();

		assertThat(published.getTitleEn()).isEqualTo("Notice");
		assertThat(published.getTextEn()).isEqualTo("Text");
	}

	@Test
	void publishReturnsEnglishFields() {
		storedBanner(1L, tenant, "T", "X", "Notice", "Text");

		BannerResDto res = service.publish(1L, List.of(PageType.HOME));

		assertThat(res.getTitleEn()).isEqualTo("Notice");
		assertThat(res.getTextEn()).isEqualTo("Text");
	}

	@Test
	void legacyBannerWithNullEnglishColumnsKeepsWorking() {
		Banner legacy = storedBanner(1L, tenant, "Obaveštenje", "Tekst", null, null);
		when(bannerRepository.findAllWithPlacements(TENANT_ID)).thenReturn(List.of(legacy));

		BannerResDto listed = service.getAll().get(0);

		assertThat(listed.getTitle()).isEqualTo("Obaveštenje");
		assertThat(listed.getText()).isEqualTo("Tekst");
		assertThat(listed.getTitleEn()).isNull();
		assertThat(listed.getTextEn()).isNull();

		BannerResDto published = service.publish(1L, List.of(PageType.HOME));
		assertThat(published.getTitleEn()).isNull();
		assertThat(published.getTextEn()).isNull();

		when(placementRepository.findAllByActiveTrueWithBanner(TENANT_ID))
				.thenReturn(List.of(publishedOn(legacy, PageType.HOME)));
		BannerResDto active = service.getActiveBanner("acme");
		assertThat(active.getTitle()).isEqualTo("Obaveštenje");
		assertThat(active.getTitleEn()).isNull();
		assertThat(active.getTextEn()).isNull();
	}
}

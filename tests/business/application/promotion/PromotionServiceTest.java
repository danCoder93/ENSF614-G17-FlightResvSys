package business.application.promotion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import business.application.access.SessionManager;
import business.domain.access.AuthenticatedPrincipal;
import business.domain.account.UserRole;
import business.domain.customer.CustomerProfile;
import business.domain.customer.PersonalDetails;
import business.domain.customer.ProfileStatus;
import business.domain.promotion.MonthlyPromotionSelection;
import business.domain.promotion.Promotion;
import business.domain.promotion.PromotionDelivery;
import business.interfaces.access.CustomerProfileRepository;
import business.interfaces.persistence.TransactionBoundary;
import business.interfaces.persistence.TransactionWork;
import business.interfaces.promotion.MonthlyPromotionSelectionRepository;
import business.interfaces.promotion.PromotionDisplayReceiptRepository;
import business.interfaces.promotion.PromotionRepository;
import business.interfaces.promotion.PromotionRepositoryScope;
import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

class PromotionServiceTest {
  @Test
  void selectsOneSharedRandomOfferAndReusesItForEachCustomer() {
    Fixture fixture = new Fixture();
    fixture.login(1, UserRole.CUSTOMER);

    fixture.service.selectionCheck();
    var firstCustomer = fixture.service.pendingForCurrentCustomer(fixture.session.generation());

    assertTrue(firstCustomer.isPresent());
    assertEquals("Offer 2", firstCustomer.orElseThrow().title());
    assertEquals(3, fixture.random.lastBound);
    assertEquals(1, fixture.scope.selections.size());

    long originalPromotionId = firstCustomer.orElseThrow().promotionId();
    fixture.session.clear();
    fixture.login(2, UserRole.CUSTOMER);
    var secondCustomer = fixture.service.pendingForCurrentCustomer(fixture.session.generation());

    assertTrue(secondCustomer.isPresent());
    assertEquals(originalPromotionId, secondCustomer.orElseThrow().promotionId());
    assertEquals(1, fixture.scope.selections.size());
  }

  @Test
  void displayedCustomerIsSuppressedBeforeReceiptCommitAndReceiptKeepsItsIdentityAfterLogout() {
    Fixture fixture = new Fixture();
    fixture.login(1, UserRole.CUSTOMER);
    var original =
        fixture.service.pendingForCurrentCustomer(fixture.session.generation()).orElseThrow();

    assertTrue(fixture.service.canPresent(original));
    var delivery = fixture.service.markPresented(original).orElseThrow();
    assertFalse(fixture.service.canPresent(original));
    assertTrue(fixture.service.pendingForCurrentCustomer(fixture.session.generation()).isEmpty());

    fixture.session.clear();
    fixture.login(2, UserRole.CUSTOMER);
    var otherCustomer =
        fixture.service.pendingForCurrentCustomer(fixture.session.generation()).orElseThrow();
    assertEquals(original.promotionId(), otherCustomer.promotionId());
    assertTrue(fixture.service.markPresented(otherCustomer).isPresent());

    fixture.service.persistDelivery(delivery);
    assertTrue(fixture.scope.receipts.contains(new CustomerMonth(11, original.month())));
    assertFalse(fixture.scope.receipts.contains(new CustomerMonth(12, original.month())));

    fixture.session.clear();
    fixture.login(1, UserRole.CUSTOMER);
    assertTrue(fixture.service.pendingForCurrentCustomer(fixture.session.generation()).isEmpty());
  }

  @Test
  void doesNotPresentAHandleAfterMonthRolloverOrFromAnotherService() {
    Fixture fixture = new Fixture();
    fixture.login(1, UserRole.CUSTOMER);
    var pending =
        fixture.service.pendingForCurrentCustomer(fixture.session.generation()).orElseThrow();
    var otherService =
        new PromotionService(
            fixture.transactions, fixture.session, fixture.clock, new ChoosingRandom(0));

    assertFalse(otherService.canPresent(pending));
    assertTrue(otherService.markPresented(pending).isEmpty());

    fixture.clock.setInstant(Instant.parse("2027-01-01T08:00:00Z"));
    assertFalse(fixture.service.canPresent(pending));
    assertTrue(fixture.service.markPresented(pending).isEmpty());
  }

  @Test
  void staffAndEmptyOfferPoolDoNotProduceCustomerDeliveriesOrSelections() {
    Fixture fixture = new Fixture();
    fixture.login(3, UserRole.FLIGHT_AGENT);
    assertTrue(fixture.service.pendingForCurrentCustomer(fixture.session.generation()).isEmpty());
    assertTrue(fixture.scope.selections.isEmpty());

    fixture.session.clear();
    fixture.login(1, UserRole.CUSTOMER);
    fixture.scope.promotions.clear();
    fixture.service.selectionCheck();
    assertTrue(fixture.service.pendingForCurrentCustomer(fixture.session.generation()).isEmpty());
    assertTrue(fixture.scope.selections.isEmpty());
  }

  private static final class Fixture {
    private final MutableClock clock =
        new MutableClock(Instant.parse("2026-12-10T18:00:00Z"), ZoneId.of("America/Edmonton"));
    private final ChoosingRandom random = new ChoosingRandom(1);
    private final SessionManager session = new SessionManager();
    private final MemoryScope scope = new MemoryScope();
    private final TransactionBoundary<PromotionRepositoryScope> transactions =
        new TransactionBoundary<>() {
          @Override
          public <T> T execute(TransactionWork<PromotionRepositoryScope, T> work) {
            return work.execute(scope);
          }
        };
    private final PromotionService service =
        new PromotionService(transactions, session, clock, random);

    private Fixture() {
      scope.promotions.add(new Promotion(1, "Offer 1", "Message 1", null, null, true));
      scope.promotions.add(new Promotion(2, "Offer 2", "Message 2", null, null, true));
      scope.promotions.add(new Promotion(3, "Offer 3", "Message 3", null, null, true));
      scope.addCustomer(1, profile(11, 1));
      scope.addCustomer(2, profile(12, 2));
      scope.addCustomer(3, profile(13, 3));
    }

    private void login(long accountId, UserRole role) {
      long generation = session.beginLoginAttempt();
      session.establishIfCurrent(generation, new AuthenticatedPrincipal(accountId, role));
    }
  }

  private static CustomerProfile profile(long customerId, long accountId) {
    return new CustomerProfile(
        customerId,
        accountId,
        new PersonalDetails("Test", "Customer", "customer" + accountId + "@example.test", null),
        ProfileStatus.ACTIVE,
        Instant.parse("2026-01-01T00:00:00Z"),
        0);
  }

  private static final class MemoryScope implements PromotionRepositoryScope {
    private final List<Promotion> promotions = new ArrayList<>();
    private final Map<Long, CustomerProfile> customersByAccount = new HashMap<>();
    private final Map<YearMonth, MonthlyPromotionSelection> selections = new HashMap<>();
    private final Set<CustomerMonth> receipts = new HashSet<>();

    @Override
    public PromotionRepository promotions() {
      return date ->
          promotions.stream()
              .filter(Promotion::active)
              .filter(
                  promotion ->
                      promotion.activeFrom() == null || !date.isBefore(promotion.activeFrom()))
              .filter(
                  promotion ->
                      promotion.activeUntil() == null || !date.isAfter(promotion.activeUntil()))
              .toList();
    }

    @Override
    public MonthlyPromotionSelectionRepository selections() {
      return new MonthlyPromotionSelectionRepository() {
        @Override
        public Optional<MonthlyPromotionSelection> find(YearMonth month) {
          return Optional.ofNullable(selections.get(month));
        }

        @Override
        public void insert(MonthlyPromotionSelection selection) {
          selections.put(selection.month(), selection);
        }
      };
    }

    @Override
    public PromotionDisplayReceiptRepository receipts() {
      return new PromotionDisplayReceiptRepository() {
        @Override
        public boolean exists(long customerId, YearMonth month) {
          return receipts.contains(new CustomerMonth(customerId, month));
        }

        @Override
        public void insert(PromotionDelivery delivery) {
          receipts.add(new CustomerMonth(delivery.customerId(), delivery.month()));
        }
      };
    }

    @Override
    public CustomerProfileRepository customers() {
      return new CustomerProfileRepository() {
        @Override
        public Optional<CustomerProfile> findById(long customerId) {
          return customersByAccount.values().stream()
              .filter(profile -> profile.customerId() == customerId)
              .findFirst();
        }

        @Override
        public Optional<CustomerProfile> findByAccountId(long accountId) {
          return Optional.ofNullable(customersByAccount.get(accountId));
        }

        @Override
        public List<CustomerProfile> list() {
          return List.copyOf(customersByAccount.values());
        }

        @Override
        public CustomerProfile insert(long accountId, PersonalDetails details, Instant now) {
          throw new UnsupportedOperationException();
        }

        @Override
        public CustomerProfile update(
            long customerId, long expectedVersion, PersonalDetails details) {
          throw new UnsupportedOperationException();
        }
      };
    }

    private void addCustomer(long accountId, CustomerProfile profile) {
      customersByAccount.put(accountId, profile);
    }
  }

  private record CustomerMonth(long customerId, YearMonth month) {}

  private static final class ChoosingRandom extends Random {
    private final int choice;
    private int lastBound;

    private ChoosingRandom(int choice) {
      this.choice = choice;
    }

    @Override
    public int nextInt(int bound) {
      lastBound = bound;
      return Math.min(choice, bound - 1);
    }
  }

  private static final class MutableClock extends Clock {
    private Instant instant;
    private final ZoneId zone;

    private MutableClock(Instant instant, ZoneId zone) {
      this.instant = instant;
      this.zone = zone;
    }

    private void setInstant(Instant instant) {
      this.instant = instant;
    }

    @Override
    public ZoneId getZone() {
      return zone;
    }

    @Override
    public Clock withZone(ZoneId zone) {
      return new MutableClock(instant, zone);
    }

    @Override
    public Instant instant() {
      return instant;
    }
  }
}

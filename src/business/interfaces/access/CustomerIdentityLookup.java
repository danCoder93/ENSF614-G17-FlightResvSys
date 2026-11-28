package business.interfaces.access;

/** Resolves a customer identity only after an application service authorizes the actor. */
public interface CustomerIdentityLookup {
  long customerIdForAccount(long accountId);
}

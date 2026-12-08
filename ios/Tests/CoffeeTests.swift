import XCTest
import StoreKit
import StoreKitTest
@testable import BeniShogi

final class CoffeeTests:XCTestCase {
    @MainActor func testStoreKitPurchaseRestoreRefundAndLevelGate()async throws {
        guard #available(iOS 17.0,*) else{throw XCTSkip("StoreKitTest purchase generation requires iOS 17; the application supports iOS 16.")}
        guard isNativeUnitTestHost && CoffeeStore.shared.fixture else{XCTFail("Unit host must not start the live store or advertising SDK before StoreKitTest setup");return}
        // The simulator's StoreKit Test purchase alone took 114 s in the last passing run (October 21) and has
        // exceeded the old 3-minute allowance in every run since; this test alone gets 6 minutes (the owner's
        // decision, December 8). What it checks is unchanged; the other tests keep the 3-minute default.
        executionTimeAllowance=360;NSLog("Coffee StoreKit: begin session setup")
        // Synchronous StoreKitTest setup/reset can wait for callbacks from the app.
        // Do not block the main actor that handles those callbacks.
        let session=try await Task.detached {let value=try SKTestSession(configurationFileNamed:"CoffeeSupport");value.disableDialogs=true;value.clearTransactions();return value}.value
        NSLog("Coffee StoreKit: session ready");addTeardownBlock {await Task.detached {session.clearTransactions()}.value}
        let defaults=UserDefaults(suiteName:UUID().uuidString)!,coffee=CoffeeStore(defaults:defaults,start:false)
        // Check the fresh locked state before querying the local store history.
        XCTAssertFalse(coffee.owned);XCTAssertEqual(coffee.effective(MatchOptions(minutes:3,humanSide:1,level:10)).level,9)
        await coffee.loadProduct();XCTAssertNotNil(coffee.product);XCTAssertEqual(coffee.product?.price,200);NSLog("Coffee StoreKit: local product loaded")
        // Exercise the app's StoreKit 2 purchase path, rather than substituting
        // the fixture purchase implementation used by separate UI tests.
        NSLog("Coffee StoreKit: beginning production purchase with visible presentation context")
        coffee.observeTransactions();await coffee.buy()
        XCTAssertTrue(coffee.owned,"The production purchase path must verify Apple's local transaction")
        NSLog("Coffee StoreKit: StoreKit 2 purchase completed")
        await coffee.refresh()
        XCTAssertTrue(coffee.owned);XCTAssertEqual(coffee.effective(MatchOptions(minutes:3,humanSide:1,level:10)).level,10);NSLog("Coffee StoreKit: verified purchase loaded")
        let restored=CoffeeStore(defaults:defaults,start:false);await restored.refresh();XCTAssertTrue(restored.owned)
        await restored.restore();XCTAssertTrue(restored.owned);XCTAssertEqual(restored.message,"購入情報を復元しました。");NSLog("Coffee StoreKit: explicit restore completed")
        // SKTestSession waits for the app to handle the refund. Keep the main actor
        // free so the production Transaction.updates listener can finish it.
        try await Task.detached {let transaction=try XCTUnwrap(session.allTransactions().first);try session.refundTransaction(identifier:transaction.identifier)}.value
        NSLog("Coffee StoreKit: refund simulation completed")
        // Up to 60 s for the refund update (owner's decision, December 8): in run 48042577997 the simulator took
        // 3.5 min for the purchase and the refund update was not delivered within the old 10 s, although the
        // entitlement check right after it saw the refund. The 6-minute limit for the whole test is unchanged.
        let deadline=Date().addingTimeInterval(60)
        while coffee.owned && Date()<deadline {try await Task.sleep(nanoseconds:100_000_000)}
        XCTAssertFalse(coffee.owned,"Verified refund update must revoke the purchase")
        await coffee.refresh();XCTAssertFalse(coffee.owned);XCTAssertEqual(coffee.effective(MatchOptions(minutes:3,humanSide:1,level:10)).level,9)
        let proof=XCTAttachment(string:"Local Apple StoreKit Test: ¥200 non-consumable, verified current entitlements, restart entitlement recovery, explicit AppStore.sync restore, refund relock. This attachment is reached only after all assertions pass. It does not prove Sandbox or production checkout; separate store testing remains required.");proof.name="coffee-storekit-result";proof.lifetime = .keepAlways;add(proof)
    }
    @MainActor func testOfferFrequencyAndPermanentHide()throws {
        let name=UUID().uuidString,defaults=UserDefaults(suiteName:name)!
        defer{defaults.removePersistentDomain(forName:name)}
        let first=CoffeeStore(defaults:defaults,start:false);first.foreground();XCTAssertFalse(first.offerPending);first.foreground();XCTAssertEqual(defaults.integer(forKey:"coffee_launches"),1)
        first.background(offerVisible:false);first.foreground();XCTAssertTrue(first.offerPending);XCTAssertEqual(defaults.integer(forKey:"coffee_launches"),2)
        first.hideOffer=true
        let restarted=CoffeeStore(defaults:defaults,start:false);restarted.foreground();XCTAssertFalse(restarted.offerPending);XCTAssertTrue(restarted.hideOffer)
        let count=defaults.integer(forKey:"coffee_launches");restarted.background(offerVisible:true);restarted.foreground();XCTAssertEqual(defaults.integer(forKey:"coffee_launches"),count)
    }
}

package com.friday.assistant.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for [SensitiveActionPolicy]: keyword classification with word
 * boundaries, the nodeId-only exemption, and dialog descriptions.
 */
class SensitiveActionPolicyTest {

    @Test
    fun `click on pay submit delete send is sensitive`() {
        assertTrue(SensitiveActionPolicy.isSensitive(AgentAction.Click(UiSelector(text = "Pay"))))
        assertTrue(SensitiveActionPolicy.isSensitive(AgentAction.Click(UiSelector(text = "Submit"))))
        assertTrue(SensitiveActionPolicy.isSensitive(AgentAction.Click(UiSelector(text = "Delete"))))
        assertTrue(SensitiveActionPolicy.isSensitive(AgentAction.Click(UiSelector(text = "Send"))))
    }

    @Test
    fun `long click on sensitive target is sensitive`() {
        assertTrue(SensitiveActionPolicy.isSensitive(AgentAction.LongClick(UiSelector(text = "Delete"))))
    }

    @Test
    fun `click on non-sensitive label is not sensitive`() {
        assertFalse(SensitiveActionPolicy.isSensitive(AgentAction.Click(UiSelector(text = "Settings"))))
        assertFalse(SensitiveActionPolicy.isSensitive(AgentAction.Click(UiSelector(text = "Search"))))
        assertFalse(SensitiveActionPolicy.isSensitive(AgentAction.Click(UiSelector(contentDesc = "Profile photo"))))
    }

    @Test
    fun `type into card number field is sensitive`() {
        assertTrue(
            SensitiveActionPolicy.isSensitive(
                AgentAction.TypeText(UiSelector(text = "Card number"), text = "4242424242424242")
            )
        )
    }

    @Test
    fun `type into cvv field is sensitive`() {
        assertTrue(
            SensitiveActionPolicy.isSensitive(
                AgentAction.TypeText(UiSelector(contentDesc = "CVV"), text = "123")
            )
        )
    }

    @Test
    fun `type into non-sensitive field is not sensitive`() {
        assertFalse(
            SensitiveActionPolicy.isSensitive(
                AgentAction.TypeText(UiSelector(text = "Search"), text = "hello")
            )
        )
    }

    @Test
    fun `informational and navigation actions are never sensitive`() {
        assertFalse(SensitiveActionPolicy.isSensitive(AgentAction.ReadScreen()))
        assertFalse(SensitiveActionPolicy.isSensitive(AgentAction.Done("done", reason = "pay the invoice")))
        assertFalse(SensitiveActionPolicy.isSensitive(AgentAction.Wait(500)))
        assertFalse(SensitiveActionPolicy.isSensitive(AgentAction.Scroll()))
        assertFalse(SensitiveActionPolicy.isSensitive(AgentAction.Swipe(1, 2, 3, 4)))
        assertFalse(SensitiveActionPolicy.isSensitive(AgentAction.Back()))
        assertFalse(SensitiveActionPolicy.isSensitive(AgentAction.Home()))
        assertFalse(SensitiveActionPolicy.isSensitive(AgentAction.OpenApp("com.example.app", reason = "open payment app")))
        assertFalse(SensitiveActionPolicy.isSensitive(AgentAction.AskUser("which one?", reason = "delete?")))
    }

    @Test
    fun `node id only click is not sensitive`() {
        assertFalse(SensitiveActionPolicy.isSensitive(AgentAction.Click(UiSelector(nodeId = 7))))
        assertFalse(SensitiveActionPolicy.isSensitive(AgentAction.LongClick(UiSelector(nodeId = 3))))
        assertFalse(SensitiveActionPolicy.isSensitive(AgentAction.TypeText(UiSelector(nodeId = 5), text = "x")))
    }

    @Test
    fun `word boundary matching on candidate text`() {
        // Whole-word matches.
        assertTrue(SensitiveActionPolicy.isSensitive(AgentAction.Click(UiSelector(text = "payment"))))
        assertTrue(SensitiveActionPolicy.isSensitive(AgentAction.Click(UiSelector(text = "Pay now"))))
        assertTrue(SensitiveActionPolicy.isSensitive(AgentAction.Click(UiSelector(text = "PAY"))))
        // Underscore and slash act as boundaries (resource-id style values).
        assertTrue(SensitiveActionPolicy.isSensitive(AgentAction.Click(UiSelector(resourceId = "com.app:id/btn_payment"))))
        assertTrue(SensitiveActionPolicy.isSensitive(AgentAction.Click(UiSelector(textContains = "delete_all"))))
        // Compounds do NOT match: no word boundary around the keyword.
        assertFalse(SensitiveActionPolicy.isSensitive(AgentAction.Click(UiSelector(text = "Paymentsys"))))
        assertFalse(SensitiveActionPolicy.isSensitive(AgentAction.Click(UiSelector(text = "reorder"))))
        assertFalse(SensitiveActionPolicy.isSensitive(AgentAction.Click(UiSelector(text = "design"))))
        assertFalse(SensitiveActionPolicy.isSensitive(AgentAction.Click(UiSelector(text = "postage"))))
    }

    @Test
    fun `camelCase labels split into words`() {
        assertTrue(SensitiveActionPolicy.isSensitive(AgentAction.Click(UiSelector(resourceId = "com.app:id/btnPay"))))
        assertTrue(SensitiveActionPolicy.isSensitive(AgentAction.Click(UiSelector(text = "PayNow"))))
        assertTrue(SensitiveActionPolicy.isSensitive(AgentAction.Click(UiSelector(text = "deleteAccount"))))
        assertTrue(SensitiveActionPolicy.isSensitive(AgentAction.Click(UiSelector(text = "checkoutButton"))))
        assertTrue(SensitiveActionPolicy.isSensitive(AgentAction.Click(UiSelector(text = "HTTPPayServer"))))
        // Camel compounds without a keyword boundary stay insensitive.
        assertFalse(SensitiveActionPolicy.isSensitive(AgentAction.Click(UiSelector(text = "openSettings"))))
        assertFalse(SensitiveActionPolicy.isSensitive(AgentAction.Click(UiSelector(text = "reorderButton"))))
    }

    @Test
    fun `log out and sign out variants are sensitive`() {
        assertTrue(SensitiveActionPolicy.isSensitive(AgentAction.Click(UiSelector(text = "Log out"))))
        assertTrue(SensitiveActionPolicy.isSensitive(AgentAction.Click(UiSelector(text = "Log Out"))))
        assertTrue(SensitiveActionPolicy.isSensitive(AgentAction.Click(UiSelector(resourceId = "com.app:id/log_out"))))
        assertTrue(SensitiveActionPolicy.isSensitive(AgentAction.Click(UiSelector(text = "logout"))))
        assertTrue(SensitiveActionPolicy.isSensitive(AgentAction.Click(UiSelector(text = "Sign out"))))
        assertTrue(SensitiveActionPolicy.isSensitive(AgentAction.Click(UiSelector(text = "sign-out"))))
        assertTrue(SensitiveActionPolicy.isSensitive(AgentAction.Click(UiSelector(text = "Log in"))))
        assertTrue(SensitiveActionPolicy.isSensitive(AgentAction.Click(UiSelector(text = "login"))))
        // "log" alone is not sensitive.
        assertFalse(SensitiveActionPolicy.isSensitive(AgentAction.Click(UiSelector(text = "Logger"))))
    }

    @Test
    fun `simple plurals and inflections are sensitive`() {
        assertTrue(SensitiveActionPolicy.isSensitive(AgentAction.Click(UiSelector(text = "Payments"))))
        assertTrue(SensitiveActionPolicy.isSensitive(AgentAction.Click(UiSelector(text = "Orders"))))
        assertTrue(SensitiveActionPolicy.isSensitive(AgentAction.Click(UiSelector(text = "Submitting"))))
        assertTrue(SensitiveActionPolicy.isSensitive(AgentAction.Click(UiSelector(text = "Approval"))))
        assertTrue(SensitiveActionPolicy.isSensitive(AgentAction.Click(UiSelector(text = "approving"))))
        assertTrue(SensitiveActionPolicy.isSensitive(AgentAction.Click(UiSelector(text = "accounts"))))
        // Doubling the consonant must not widen the match beyond keywords.
        assertFalse(SensitiveActionPolicy.isSensitive(AgentAction.Click(UiSelector(text = "Running"))))
        assertFalse(SensitiveActionPolicy.isSensitive(AgentAction.Click(UiSelector(text = "designing"))))
    }

    @Test
    fun `credential and security keywords are sensitive`() {
        assertTrue(
            SensitiveActionPolicy.isSensitive(
                AgentAction.TypeText(UiSelector(text = "Password"), text = "not-a-real-secret")
            )
        )
        assertTrue(SensitiveActionPolicy.isSensitive(AgentAction.Click(UiSelector(text = "PIN"))))
        assertTrue(
            SensitiveActionPolicy.isSensitive(
                AgentAction.TypeText(UiSelector(contentDesc = "OTP"), text = "000000")
            )
        )
        assertTrue(
            SensitiveActionPolicy.isSensitive(
                AgentAction.TypeText(UiSelector(text = "CVC"), text = "000")
            )
        )
        assertTrue(SensitiveActionPolicy.isSensitive(AgentAction.Click(UiSelector(text = "Account"))))
        assertTrue(SensitiveActionPolicy.isSensitive(AgentAction.Click(UiSelector(text = "auth code"))))
        assertTrue(SensitiveActionPolicy.isSensitive(AgentAction.Click(UiSelector(text = "Security"))))
        // Words merely containing a keyword stay insensitive.
        assertFalse(SensitiveActionPolicy.isSensitive(AgentAction.Click(UiSelector(text = "Designer"))))
        assertFalse(SensitiveActionPolicy.isSensitive(AgentAction.Click(UiSelector(text = "author"))))
    }

    @Test
    fun `reason and remaining selector criteria are scanned`() {
        assertTrue(
            SensitiveActionPolicy.isSensitive(
                AgentAction.Click(UiSelector(nodeId = 3), reason = "tap the delete option")
            )
        )
        assertTrue(
            SensitiveActionPolicy.isSensitive(
                AgentAction.Click(UiSelector(contentDesc = "Remove item"))
            )
        )
        assertTrue(
            SensitiveActionPolicy.isSensitive(
                AgentAction.Click(UiSelector(textContains = "checkout"))
            )
        )
    }

    @Test
    fun `describe formats click long click and type text`() {
        assertEquals(
            "Click \"Pay\"",
            SensitiveActionPolicy.describe(AgentAction.Click(UiSelector(text = "Pay")))
        )
        assertEquals(
            "Long press \"Delete\"",
            SensitiveActionPolicy.describe(AgentAction.LongClick(UiSelector(text = "Delete")))
        )
        assertEquals(
            "Type \"${SensitiveActionPolicy.TYPED_TEXT_MASK}\" into \"Card number\"",
            SensitiveActionPolicy.describe(
                AgentAction.TypeText(UiSelector(text = "Card number"), text = "4242")
            )
        )
    }

    @Test
    fun `className counts as a descriptive criterion`() {
        // A nodeId plus a sensitive className is still sensitive: the class
        // name is a real label the dialog can show.
        assertTrue(
            SensitiveActionPolicy.isSensitive(
                AgentAction.Click(UiSelector(nodeId = 4, className = "DeleteButton"))
            )
        )
        // A neutral className alone stays insensitive.
        assertFalse(
            SensitiveActionPolicy.isSensitive(
                AgentAction.Click(UiSelector(nodeId = 4, className = "Frame"))
            )
        )
    }

    @Test
    fun `describe falls back to className when no other label exists`() {
        assertEquals(
            "Click \"Frame\"",
            SensitiveActionPolicy.describe(
                AgentAction.Click(UiSelector(nodeId = 1, className = "Frame"))
            )
        )
    }

    @Test
    fun `describe never renders the typed payload`() {
        val description = SensitiveActionPolicy.describe(
            AgentAction.TypeText(UiSelector(text = "Card number"), text = "4242424242424242")
        )
        // The raw secret must be absent from every user-visible label.
        assertFalse(description.contains("4242424242424242"))
        assertFalse(description.contains("4242"))
        // The target label is kept, and the mask stands in for the payload.
        assertTrue(description.contains("Card number"))
        assertTrue(description.contains(SensitiveActionPolicy.TYPED_TEXT_MASK))
    }

    @Test
    fun `masked typed text is always the fixed mask`() {
        assertEquals(SensitiveActionPolicy.TYPED_TEXT_MASK, SensitiveActionPolicy.maskedTypedText())
    }

    @Test
    fun `describe falls back gracefully without criteria`() {
        assertEquals("Click \"target\"", SensitiveActionPolicy.describe(AgentAction.Click(UiSelector(nodeId = 1))))
        assertEquals("ReadScreen", SensitiveActionPolicy.describe(AgentAction.ReadScreen()))
    }

    @Test
    fun `explain names the risk category`() {
        assertEquals(
            SensitiveActionPolicy.PAYMENT_EXPLANATION,
            SensitiveActionPolicy.explain(AgentAction.Click(UiSelector(text = "Pay")))
        )
        assertEquals(
            SensitiveActionPolicy.DESTRUCTIVE_EXPLANATION,
            SensitiveActionPolicy.explain(AgentAction.Click(UiSelector(text = "Delete")))
        )
        assertEquals(
            SensitiveActionPolicy.CREDENTIAL_EXPLANATION,
            SensitiveActionPolicy.explain(AgentAction.TypeText(UiSelector(text = "Password"), text = "x"))
        )
        assertEquals(
            SensitiveActionPolicy.SHARING_EXPLANATION,
            SensitiveActionPolicy.explain(AgentAction.Click(UiSelector(text = "Send")))
        )
        assertEquals(
            SensitiveActionPolicy.SHARING_EXPLANATION,
            SensitiveActionPolicy.explain(AgentAction.Click(UiSelector(text = "Submit")))
        )
    }

    @Test
    fun `explain prefers destructive over credential for delete account`() {
        assertEquals(
            SensitiveActionPolicy.DESTRUCTIVE_EXPLANATION,
            SensitiveActionPolicy.explain(AgentAction.Click(UiSelector(text = "Delete account")))
        )
    }

    @Test
    fun `explain classifies log out and log in variants`() {
        assertEquals(
            SensitiveActionPolicy.DESTRUCTIVE_EXPLANATION,
            SensitiveActionPolicy.explain(AgentAction.Click(UiSelector(text = "Log out")))
        )
        assertEquals(
            SensitiveActionPolicy.CREDENTIAL_EXPLANATION,
            SensitiveActionPolicy.explain(AgentAction.Click(UiSelector(text = "Sign in")))
        )
    }

    @Test
    fun `explain falls back for unclassified or node id only actions`() {
        assertEquals(
            SensitiveActionPolicy.DEFAULT_EXPLANATION,
            SensitiveActionPolicy.explain(AgentAction.Click(UiSelector(nodeId = 7)))
        )
        assertEquals(
            SensitiveActionPolicy.DEFAULT_EXPLANATION,
            SensitiveActionPolicy.explain(AgentAction.Click(UiSelector(text = "Settings")))
        )
        assertEquals(
            SensitiveActionPolicy.PAYMENT_EXPLANATION,
            SensitiveActionPolicy.explain(AgentAction.TypeText(UiSelector(text = "Card number"), text = "4242"))
        )
    }
}
package dev.marzahn.gloriana.logic.network

import java.net.InetAddress
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PrivateAddressesTest {
  private fun address(literal: String) = InetAddress.getByName(literal)

  @Test
  fun privateAddressesAreTheOwnNetworkRanges() {
    listOf(
      "127.0.0.1", "10.1.2.3", "172.16.0.1", "192.168.1.20", "169.254.1.1", "100.64.0.1", "100.127.255.254",
      "::1", "fe80::1", "fd12::1", "fd7a:115c:a1e0::1",
    ).forEach { assertTrue(address(it).isPrivate(), it) }
    listOf("8.8.8.8", "172.32.0.1", "100.128.0.1", "100.63.255.255", "2001:4860::8888", "0.0.0.0", "fec0::1")
      .forEach { assertFalse(address(it).isPrivate(), it) }
  }

  @Test
  fun theLocalNetworkIsThePrivateRangesButNotThisDevice() {
    listOf("10.0.2.2", "172.16.0.1", "192.168.1.20", "169.254.1.1", "100.64.0.1", "fe80::1", "fd12::1")
      .forEach { assertTrue(address(it).needsLocalNetwork(), it) }
    listOf("127.0.0.1", "::1", "8.8.8.8", "2001:4860::8888")
      .forEach { assertFalse(address(it).needsLocalNetwork(), it) }
  }
}

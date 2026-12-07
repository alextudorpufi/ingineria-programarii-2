package ro.marketplace.app.security.coverage;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ro.marketplace.app.security.CidrBlock;

import java.net.InetAddress;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CidrBlockCoverageTest {

    @Test
    @DisplayName("blank and unresolvable CIDR values are rejected")
    void invalidValues() {
        assertThatThrownBy(() -> CidrBlock.parse(null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("blank");
        assertThatThrownBy(() -> CidrBlock.parse("  "))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> CidrBlock.parse("300.300.300.300/24"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Invalid CIDR address");
    }

    @Test
    @DisplayName("non-byte-aligned prefixes mask the trailing bits")
    void nonAlignedPrefix() throws Exception {
        CidrBlock block = CidrBlock.parse("192.168.16.0/20");

        assertThat(block.matches(InetAddress.getByName("192.168.31.255"))).isTrue();
        assertThat(block.matches(InetAddress.getByName("192.168.32.1"))).isFalse();
    }

    @Test
    @DisplayName("IPv4-mapped IPv6 candidates match an IPv4 block")
    void ipv4MappedCandidate() throws Exception {
        CidrBlock block = CidrBlock.parse("203.0.113.7/32");
        byte[] mapped = new byte[16];
        mapped[10] = (byte) 0xFF;
        mapped[11] = (byte) 0xFF;
        mapped[12] = (byte) 203;
        mapped[13] = (byte) 0;
        mapped[14] = (byte) 113;
        mapped[15] = (byte) 7;

        assertThat(block.matches(java.net.Inet6Address.getByAddress(null, mapped, -1))).isTrue();

        mapped[15] = (byte) 8;
        assertThat(block.matches(java.net.Inet6Address.getByAddress(null, mapped, -1))).isFalse();
    }

    @Test
    @DisplayName("a native IPv6 block keeps its 16-byte form")
    void nativeIpv6() throws Exception {
        CidrBlock block = CidrBlock.parse("2001:db8::/32");

        assertThat(block.matches(InetAddress.getByName("2001:db8::1"))).isTrue();
        assertThat(block.matches(InetAddress.getByName("2001:db9::1"))).isFalse();
    }

    @Test
    @DisplayName("negative and oversized prefixes are rejected")
    void invalidPrefix() {
        assertThatThrownBy(() -> CidrBlock.parse("10.0.0.0/33"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("prefix");
        assertThatThrownBy(() -> CidrBlock.parse("10.0.0.0/-1"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("prefix");
    }

    @Test
    @DisplayName("non-mapped 16-byte addresses are left in their IPv6 form")
    void nonMappedIpv6Addresses() throws Exception {
        CidrBlock block = CidrBlock.parse("203.0.113.7/32");

        byte[] zeroPrefix = new byte[16];
        zeroPrefix[15] = 1;
        assertThat(block.matches(java.net.Inet6Address.getByAddress(null, zeroPrefix, -1))).isFalse();

        byte[] partialMapping = new byte[16];
        partialMapping[10] = (byte) 0xFF;
        partialMapping[11] = 0;
        partialMapping[15] = 7;
        assertThat(block.matches(java.net.Inet6Address.getByAddress(null, partialMapping, -1))).isFalse();
    }
}

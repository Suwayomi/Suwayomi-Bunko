use std::net::{IpAddr, Ipv4Addr, Ipv6Addr};

use reqwest::dns::{Addrs, Name, Resolve, Resolving};
use reqwest::redirect;

use super::host_lookup::lookup;
use url::{Host, Url};

const MAX_REDIRECTS: usize = 10;
const LOCAL_SUFFIXES: [&str; 5] = ["localhost", "local", "internal", "lan", "home.arpa"];

pub fn is_public_url(url: &Url) -> bool {
    if !matches!(url.scheme(), "http" | "https") || !url.username().is_empty() || url.password().is_some() {
        return false;
    }
    match url.host() {
        Some(Host::Domain(domain)) => is_public_name(domain),
        _ => false,
    }
}

fn is_public_name(domain: &str) -> bool {
    let domain = domain.trim_end_matches('.').to_ascii_lowercase();
    domain.contains('.')
        && !LOCAL_SUFFIXES.iter().any(|suffix| domain == *suffix || domain.strip_suffix(suffix).is_some_and(|rest| rest.ends_with('.')))
}

fn is_public_ip(ip: IpAddr) -> bool {
    match ip {
        IpAddr::V4(v4) => is_public_ipv4(v4),
        IpAddr::V6(v6) => is_public_ipv6(v6),
    }
}

fn is_public_ipv4(ip: Ipv4Addr) -> bool {
    let octets = ip.octets();
    let is_this_network = octets[0] == 0;
    let is_cgnat = octets[0] == 100 && (octets[1] & 0b1100_0000) == 64;
    let is_ietf_protocol = octets[0] == 192 && octets[1] == 0 && octets[2] == 0;
    let is_reserved = octets[0] >= 240;
    !(is_this_network
        || ip.is_loopback()
        || ip.is_private()
        || ip.is_link_local()
        || ip.is_multicast()
        || ip.is_broadcast()
        || ip.is_documentation()
        || is_cgnat
        || is_ietf_protocol
        || is_reserved)
}

fn is_public_ipv6(ip: Ipv6Addr) -> bool {
    if let Some(v4) = ip.to_ipv4_mapped() {
        return is_public_ipv4(v4);
    }
    let segments = ip.segments();
    let is_ula = (segments[0] & 0xfe00) == 0xfc00;
    let is_link_local = (segments[0] & 0xffc0) == 0xfe80;
    let is_documentation = segments[0] == 0x2001 && segments[1] == 0x0db8;
    let is_site_local = (segments[0] & 0xffc0) == 0xfec0;
    !(ip.is_unspecified() || ip.is_loopback() || ip.is_multicast() || is_ula || is_link_local || is_documentation || is_site_local)
}

pub struct PublicResolver;

impl Resolve for PublicResolver {
    fn resolve(&self, name: Name) -> Resolving {
        Box::pin(async move {
            let addrs = lookup(name.as_str()).await?;
            if let Some(bad) = addrs.iter().find(|a| !is_public_ip(a.ip())) {
                return Err(format!("{} resolved to the non-public address {}", name.as_str(), bad.ip()).into());
            }
            Ok(Box::new(addrs.into_iter()) as Addrs)
        })
    }
}

pub fn redirect_policy() -> redirect::Policy {
    redirect::Policy::custom(|attempt| {
        if attempt.previous().len() >= MAX_REDIRECTS {
            let message = format!("More than {MAX_REDIRECTS} redirects");
            attempt.error(message)
        } else if is_public_url(attempt.url()) {
            attempt.follow()
        } else {
            let message = format!("Redirect to a non-public address {}", attempt.url());
            attempt.error(message)
        }
    })
}

#[cfg(test)]
mod tests {
    use std::net::IpAddr;
    use std::str::FromStr;

    use reqwest::dns::{Name, Resolve};
    use url::Url;

    use super::{is_public_ip, is_public_url, PublicResolver};

    fn ip(text: &str) -> IpAddr {
        text.parse().unwrap()
    }

    #[test]
    fn local_and_reserved_addresses_are_not_public() {
        for text in [
            "127.0.0.1",
            "127.8.8.8",
            "0.0.0.0",
            "0.1.2.3",
            "10.0.0.1",
            "10.255.255.255",
            "172.16.0.1",
            "172.31.255.254",
            "192.168.0.1",
            "192.168.255.255",
            "169.254.169.254",
            "100.64.0.1",
            "100.127.255.254",
            "192.0.0.8",
            "192.0.2.1",
            "224.0.0.1",
            "240.0.0.1",
            "255.255.255.255",
            "::",
            "::1",
            "fc00::1",
            "fd12:3456::1",
            "fe80::1",
            "fec0::1",
            "ff02::1",
            "2001:db8::1",
            "::ffff:127.0.0.1",
            "::ffff:10.0.0.1",
            "::ffff:192.168.1.1",
        ] {
            assert!(!is_public_ip(ip(text)), "{text} counted as public");
        }
    }

    #[test]
    fn public_addresses_pass() {
        for text in ["8.8.8.8", "1.1.1.1", "172.32.0.1", "100.128.0.1", "198.18.0.1", "2606:4700::1111", "::ffff:8.8.8.8"] {
            assert!(is_public_ip(ip(text)), "{text} counted as non-public");
        }
    }

    #[test]
    fn urls_need_a_public_host_name() {
        for text in [
            "http://localhost/x.jpg",
            "http://LOCALHOST./x.jpg",
            "http://a.localhost/x.jpg",
            "http://printer.local/x.jpg",
            "http://router.lan/",
            "http://box.home.arpa/",
            "http://db.internal/",
            "http://nas/",
            "http://127.0.0.1/x.jpg",
            "http://0x7f.1/x.jpg",
            "http://2130706433/x.jpg",
            "http://8.8.8.8/x.jpg",
            "http://[::1]/x.jpg",
            "http://[fc00::1]/x.jpg",
            "http://user:pw@example.com/x.jpg",
            "ftp://example.com/x.jpg",
            "file:///etc/passwd",
        ] {
            assert!(!is_public_url(&Url::parse(text).unwrap()), "{text} accepted");
        }
        for text in ["https://s4.anilist.co/x.jpg", "http://uploads.mangadex.org/c.png", "https://local.example.com/", "https://example.lane/"] {
            assert!(is_public_url(&Url::parse(text).unwrap()), "{text} rejected");
        }
    }

    #[tokio::test]
    async fn the_resolver_refuses_names_of_local_addresses() {
        let resolved = PublicResolver.resolve(Name::from_str("localhost").unwrap()).await;
        assert!(resolved.is_err());
    }
}

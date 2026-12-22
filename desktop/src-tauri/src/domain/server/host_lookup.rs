use std::net::SocketAddr;

use reqwest::dns::{Addrs, Name, Resolve, Resolving};

#[derive(Debug, thiserror::Error)]
#[error("Could not find the host {host}: {source}")]
pub struct HostNotFound {
    host: String,
    source: std::io::Error,
}

pub async fn lookup(host: &str) -> Result<Vec<SocketAddr>, HostNotFound> {
    let not_found = |source| HostNotFound { host: host.to_owned(), source };
    let addrs: Vec<SocketAddr> = tokio::net::lookup_host((host, 0)).await.map_err(not_found)?.collect();
    if addrs.is_empty() {
        return Err(not_found(std::io::Error::new(std::io::ErrorKind::NotFound, "no addresses")));
    }
    Ok(addrs)
}

pub struct SystemResolver;

impl Resolve for SystemResolver {
    fn resolve(&self, name: Name) -> Resolving {
        Box::pin(async move { Ok(Box::new(lookup(name.as_str()).await?.into_iter()) as Addrs) })
    }
}

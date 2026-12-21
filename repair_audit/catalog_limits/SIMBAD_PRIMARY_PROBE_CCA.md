# SIMBAD Investigation dispatch during a primary TAP outage

The existing graphical Investigation analyses previously skipped SIMBAD
whenever the **Strasbourg-only** health probe failed. That also prevented
the official TAP mirror attempts and CDS Sesame fallback from ever running.
An explicit valid investigation query now reaches the existing provider
chain even when the primary TAP probe is offline. The warning is advisory
and is not formatted as an empty search result. A named-position result
gets its own status, is not added to the main analytics, and does not
trigger an empty/live TAP claim or mark a TAP endpoint healthy.

Direct synchronous GET for SELECT TOP 1 main_id,ra,dec FROM basic from the
current runner returned HTTP 404 from Strasbourg, 503 from IDIA, and no
HTTP headers within 25 seconds from CfA. None is a zero-row scientific
result. The official CDS Sesame fallback remains independently named and
cached when the resolver reports so.

- [CDS SIMBAD incident and official mirror list](https://simbad.cds.unistra.fr/)
- [CDS IDIA TAP interface](https://simbad.idia.ac.za/simbad/sim-tap/)
- [IVOA TAP 1.1](https://ivoa.net/documents/TAP/20190927/REC-TAP-1.1.html)

The focused regression passes an offline primary probe through the same
dispatch function used by the Investigation ViewModel, then parses the
previously captured official Sesame M31 response. It exercises both
successful dispatch and invalid-query suppression. It does not substitute
a test callback for evidence of a restored upstream TAP server.

Fresh Sesame-only M31 transport checks both returned HTTP 200: IDIA
RA 10.6847083°, Dec +41.26875° and CfA RA 10.68470833°, Dec +41.26875°.
Both marked the result “from cache.” Raw body SHA-256:
- IDIA: 3394a354c35715d1bf5e273203e9744fa12a1988bd85e086d31b283576b6c2c1
- CfA: 957b9108df20fd5c5ec0e84132828169b53a3dbd58004ce8d22b8bbad6b8e05a

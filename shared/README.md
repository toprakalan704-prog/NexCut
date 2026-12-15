# Exchange draft 1

The native Studio v2 project remains JSON. Mobile keeps its v1/v2 Edit codec in a revision store. The reference implementation here is separate from both readers. Do not rename an existing project or use it as the write destination.

Run `python -B -m unittest discover -s shared -v` from the repository root. The fixture uses the hash of the three bytes abc, not a playable clip. All times are integer microseconds. One reference per asset ID points to a logical media slot. Callers supply the local files separately. Unknown project fields and effects survive round trips. Unsupported versions fail closed. A hash checks consistency, not authorship.

The exchange reader accepts only two uncompressed regular JSON entries and never extracts them to disk. This revision deliberately excludes embedded media. Do not treat arbitrary extra fields as executable effects or resource locations. Do not include private paths in extensions. Native imports, explicit media-copy mode and migration of richer track and credit data need lossless platform fixtures before release.

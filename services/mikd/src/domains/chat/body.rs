use super::{
    HistoryError, links, mentions,
    model::{MAX_BODY_PARTS, link_reference, player_principal, valid_run},
};
use mik_protocol::wire::{
    ChatBody, ChatPart, ChatReference, ChatTextGroup, ChatTextRun, ChatTextStyle,
    chat_part::Content,
    chat_reference::{Audience, Target},
};
use std::ops::Range;

/// An ingress decides which text still needs interpretation. Resolved parts are never scanned.
pub(crate) enum BodyInput {
    Text(ChatTextRun),
    Resolved(ChatPart),
}

pub(super) fn assemble(
    input: impl IntoIterator<Item = BodyInput>,
    lookup: Option<mentions::Lookup<'_>>,
) -> Result<ChatBody, HistoryError> {
    let mut builder = BodyBuilder {
        broadcast: false,
        parts: Vec::new(),
        remaining: mentions::RESOLUTION_LIMIT,
        lookup,
    };
    let mut text = String::new();
    let mut spans = Vec::new();
    for part in input {
        if let BodyInput::Text(run) = part {
            let start = text.len();
            text.push_str(&run.text);
            spans.push((start..text.len(), run.style));
            continue;
        }
        builder.parse_text(&text, &spans);
        text.clear();
        spans.clear();
        match part {
            BodyInput::Resolved(part) => builder.parts.push(part),
            BodyInput::Text(_) => {}
        }
        builder.check_size()?;
    }
    builder.parse_text(&text, &spans);
    builder.check_size()?;
    Ok(ChatBody {
        parts: builder.parts,
    })
}

/// Resolve every editable group with one audience and one per-message mention budget.
pub(super) fn resolve_groups(
    groups: Vec<ChatTextGroup>,
    lookup: Option<mentions::Lookup<'_>>,
    broadcast: bool,
) -> Result<Vec<ChatBody>, HistoryError> {
    let mut builder = BodyBuilder {
        parts: Vec::new(),
        remaining: mentions::RESOLUTION_LIMIT,
        lookup,
        broadcast,
    };
    let mut result = Vec::with_capacity(groups.len());
    let mut size = 0;
    for group in groups {
        if !(1..=MAX_BODY_PARTS).contains(&group.runs.len()) || !group.runs.iter().all(valid_run) {
            return Err(HistoryError::Invalid("invalid styled text group"));
        }
        let mut text = String::new();
        let mut spans = Vec::with_capacity(group.runs.len());
        for run in group.runs {
            let start = text.len();
            text.push_str(&run.text);
            spans.push((start..text.len(), run.style));
        }
        builder.parse_text(&text, &spans);
        size += builder.parts.len();
        if size > MAX_BODY_PARTS {
            return Err(HistoryError::Invalid("invalid chat body size"));
        }
        result.push(ChatBody {
            parts: std::mem::take(&mut builder.parts),
        });
    }
    Ok(result)
}

type StyledRange = (Range<usize>, Option<ChatTextStyle>);

struct BodyBuilder<'a> {
    broadcast: bool,
    parts: Vec<ChatPart>,
    remaining: usize,
    lookup: Option<mentions::Lookup<'a>>,
}

impl BodyBuilder<'_> {
    fn check_size(&self) -> Result<(), HistoryError> {
        if self.parts.len() > MAX_BODY_PARTS {
            return Err(HistoryError::Invalid("invalid chat body size"));
        }
        Ok(())
    }

    fn push(&mut self, content: Content) {
        self.parts.push(ChatPart {
            content: Some(content),
        });
    }

    fn plain(&mut self, runs: impl IntoIterator<Item = ChatTextRun>) {
        self.parts.extend(runs.into_iter().map(|run| ChatPart {
            content: Some(Content::Text(run)),
        }));
    }

    fn parse_text(&mut self, text: &str, spans: &[StyledRange]) {
        if text.is_empty() {
            return;
        }
        let mut head = 0;
        for link in links::find(text) {
            self.unlinked(text, spans, head..link.range.start);
            let runs = if link.label == text[link.range.clone()] {
                styled_runs(text, spans, link.range.clone()).collect()
            } else {
                let style = spans
                    .iter()
                    .find(|(range, _)| range.contains(&link.range.start))
                    .and_then(|(_, style)| *style);
                vec![ChatTextRun {
                    text: link.label,
                    style,
                }]
            };
            self.push(Content::Reference(link_reference(link.uri, runs, true)));
            head = link.range.end;
        }
        self.unlinked(text, spans, head..text.len());
    }

    fn unlinked(&mut self, text: &str, spans: &[StyledRange], range: Range<usize>) {
        let mut cursor = range.start;
        for start in mentions::starts(text, range.clone()) {
            if start < cursor || links::inside_url(text, start) {
                continue;
            }
            let after = start + 1;
            let broadcast = self.broadcast
                && text[after..range.end].get(..3).is_some_and(|name| {
                    name.eq_ignore_ascii_case("all") && mentions::boundary(&text[after + 3..])
                });
            let (end, target) = if broadcast {
                (after + 3, Target::Audience(Audience {}))
            } else if self.remaining > 0
                && let Some((end, player)) = self
                    .lookup
                    .as_mut()
                    .and_then(|lookup| lookup.resolve(text, after..range.end))
            {
                self.remaining -= 1;
                (end, Target::Person(player_principal(player)))
            } else {
                continue;
            };
            let content = Content::Reference(ChatReference {
                runs: styled_runs(text, spans, start..end).collect(),
                target: Some(target),
            });
            self.plain(styled_runs(text, spans, cursor..start));
            cursor = end;
            self.push(content);
        }
        self.plain(styled_runs(text, spans, cursor..range.end));
    }
}

fn styled_runs<'a>(
    text: &'a str,
    spans: &'a [StyledRange],
    range: Range<usize>,
) -> impl Iterator<Item = ChatTextRun> + 'a {
    spans.iter().filter_map(move |(span, style)| {
        let start = range.start.max(span.start);
        let end = range.end.min(span.end);
        (start < end).then(|| ChatTextRun {
            text: text[start..end].into(),
            style: *style,
        })
    })
}

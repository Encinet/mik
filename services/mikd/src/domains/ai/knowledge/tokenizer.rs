use icu_casemap::CaseMapper;
use icu_segmenter::{
    WordSegmenter, iterators::WordBreakIteratorWithWordType, options::WordBreakInvariantOptions,
    scaffold::Utf8,
};
use tantivy::tokenizer::{Token, TokenStream, Tokenizer};
use unicode_normalization::{UnicodeNormalization, char::is_combining_mark};

const MAX_TOKEN_BYTES: usize = 1024;

#[derive(Clone)]
pub(super) struct IcuTokenizer;
pub(super) struct IcuTokens<'a> {
    input: &'a str,
    boundaries: WordBreakIteratorWithWordType<'static, 'a, Utf8>,
    previous: usize,
    position: usize,
    current: Token,
}

impl Tokenizer for IcuTokenizer {
    type TokenStream<'a> = IcuTokens<'a>;
    fn token_stream<'a>(&'a mut self, text: &'a str) -> IcuTokens<'a> {
        IcuTokens {
            input: text,
            boundaries: WordSegmenter::new_auto(WordBreakInvariantOptions::default())
                .segment_str(text)
                .iter_with_word_type(),
            previous: 0,
            position: 0,
            current: Token::default(),
        }
    }
}

impl TokenStream for IcuTokens<'_> {
    fn advance(&mut self) -> bool {
        for (end, kind) in self.boundaries.by_ref() {
            let start = std::mem::replace(&mut self.previous, end);
            if !kind.is_word_like() {
                continue;
            }
            let word = &self.input[start..end];
            let term = &mut self.current.text;
            term.clear();
            if word.is_ascii() {
                if word.len() > MAX_TOKEN_BYTES {
                    continue;
                }
                term.push_str(word);
                term.make_ascii_lowercase();
            } else {
                let folded = CaseMapper::new().fold_string(word);
                term.extend(
                    folded
                        .nfkd()
                        .filter(|c| !is_combining_mark(*c))
                        .take(MAX_TOKEN_BYTES + 1),
                );
            }
            if term.is_empty() || term.len() > MAX_TOKEN_BYTES {
                continue;
            }
            self.current.offset_from = start;
            self.current.offset_to = end;
            self.current.position = self.position;
            self.current.position_length = 1;
            self.position += 1;
            return true;
        }
        false
    }
    fn token(&self) -> &Token {
        &self.current
    }
    fn token_mut(&mut self) -> &mut Token {
        &mut self.current
    }
}

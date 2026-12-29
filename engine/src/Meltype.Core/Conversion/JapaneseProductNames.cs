// SPDX-License-Identifier: GPL-3.0-or-later
// Added by Awai, 2026-12-28. Only the spelling is changed, never the segment boundaries.
using System.Collections.Frozen;
using Meltype.Libraries.Lexicon;
using Meltype.Notation;

namespace Meltype.Conversion;

/// <summary>
/// Limit the extra recasing of common words to software names that touch a Japanese
/// segment. Keep a canonical form only when there is a non-rare reading or it is
/// written in all caps. StandsAlone still guards paths, quotes and identifiers.
/// </summary>
internal static class JapaneseProductNames
{
    private static readonly Lazy<FrozenSet<string>> Products = new(() =>
        new[] { "apps.txt", "developer-tools.txt", "web-services.txt" }
            .SelectMany(file => WordDictionary.ReadEmbedded(file))
            .Where(word => word.Class == WordClass.ProperNoun && !word.RareSpelling &&
                word.Spelling is { Length: >= 4 } && word.Spelling.All(char.IsAsciiLetterLower) &&
                word.Surface.All(char.IsAsciiLetter) && word.Surface.Any(char.IsAsciiLetterUpper) &&
                (word.Readings.Any(r => !r.Rare) || word.Surface.All(char.IsAsciiLetterUpper)))
            .Select(word => word.Surface)
            .ToFrozenSet(StringComparer.Ordinal));

    public static string? Recase(IReadOnlyList<TextSpan> spans, int index, TypedEnglishContext context)
    {
        if (!context.FormatSoftwareNames) return null;
        var raw = spans[index].Text;
        if (raw.Length < 4 || !raw.All(char.IsAsciiLetterLower)) return null;
        bool IsJapanese(int j) => j >= 0 && j < spans.Count && spans[j].Kind == SpanKind.Japanese &&
            spans[j].Text.Any(char.IsAsciiLetter);
        if (!IsJapanese(index - 1) && !IsJapanese(index + 1)) return null;
        return context.Canonical(raw) is { } name && Products.Value.Contains(name) ? name : null;
    }
}

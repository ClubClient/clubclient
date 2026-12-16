#!/usr/bin/env bash
# Do the mixin's startup job, offline, before a human does it for us.
#
# WHY THIS EXISTS
#   An @Inject/@At target is a STRING. javac never reads it, so the mod compiles clean, passes every test,
#   ships every class — and dies on the first frame with "Scanned 0 target(s)", because "required": true
#   makes a missed target fatal. Ported that way, each broken injection costs one full game launch and a
#   human reading a crash log. We spent four of those before writing this.
#
# WHAT IT CHECKS
#   Every @Mixin target class, every method = "...", every @At(target = "L...;name(desc)ret") in the
#   STONECUTTER-RESOLVED sources for one version — against that version's real Minecraft jar.
#
# WHAT IT DOES NOT CHECK (say it out loud, a quiet gap is how instruments lie)
#   That an @At(value="INVOKE") call still OCCURS INSIDE its enclosing method. club$noSwapDipOnDamage
#   proved that gap is real: every name existed, and the injection still failed, because the call had moved
#   one frame down into a new helper. Launch remains the judge; this only makes launch worth doing.
#
# USAGE
#   tools/check-mixins.sh 1.21.8
set -uo pipefail
MC="${1:?usage: check-mixins.sh <mc-version>   e.g. 1.21.8}"

# Stonecutter only GENERATES a resolved copy for the inactive nodes; the active one compiles straight out
# of src/, where the //? comments already read the way that version wants. So: generated if present, src if
# not — and src IS the resolved form for whichever version stonecutter.gradle currently points at.
SRC="versions/$MC/build/generated/stonecutter/main/java/com/club/mixin"
if [ ! -d "$SRC" ]; then
    ACTIVE=$(grep -oP 'stonecutter\.active\s*"\K[^"]+' stonecutter.gradle 2>/dev/null)
    if [ "$MC" = "$ACTIVE" ]; then
        SRC="src/main/java/com/club/mixin"
    else
        echo "no resolved sources for $MC (active is '$ACTIVE') — run ./gradlew :$MC:compileJava first"; exit 2
    fi
fi
[ -d "$SRC" ] || { echo "no sources at $SRC"; exit 2; }

# The loom cache jar is mapped to NAMED (yarn) — the same names the sources use. No remapping needed;
# earlier this script compared intermediary against named and called everything MISSING.
YARN=$(grep '^yarn_mappings=' "versions/$MC/gradle.properties" | cut -d= -f2 | tr -d '\r')
MCJAR=$(find ~/.gradle/caches/fabric-loom/minecraftMaven -name "minecraft-merged-$MC-net.fabricmc.yarn.*.$YARN-v2.jar" 2>/dev/null | head -1)
[ -n "$MCJAR" ] || { echo "no Minecraft $MC jar in the loom cache"; exit 2; }

echo "sources : $SRC"
echo "mc jar  : $(basename "$MCJAR")"
echo

# Does CLASS, OR ANY ANCESTOR, have a method called NAME?
#
# javap lists DECLARED members only, and a mixin does not care: an INVOKEVIRTUAL on ClientPlayerEntity
# resolves getAttackCooldownProgress up on PlayerEntity and always has. Without this walk the script cried
# wolf over THREE targets in the SHIPPED, WORKING 1.21.1 build — which is exactly why it gets calibrated
# against that build before it is ever pointed at a new one. An instrument is not trustworthy because it
# found something; it is trustworthy because it stays quiet where nothing is wrong.
has_method() {
    local cls="$1" name="$2" seen=0
    while [ -n "$cls" ] && [ "$seen" -lt 12 ]; do
        local out
        out=$(dump_class members "$cls" 2>/dev/null) || return 1
        [ -z "$out" ] && return 1
        grep -q "[ .]$name(" <<< "$out" && return 0
        # NOT head -1: javap's first line is 'Compiled from "Foo.java"' and the declaration with `extends`
        # is the SECOND. Reading line one found no superclass, the walk never climbed, and three inherited
        # targets were reported broken in a build that ships and works.
        cls=$(echo "$out" | grep -m1 -oP '^[a-z ]*(class|interface) \S+ extends \K[A-Za-z0-9_.$]+')
        seen=$((seen + 1))
    done
    return 1
}

FAILFILE=$(mktemp) || exit 2

STRIP=$(mktemp -d) || exit 2
trap 'rm -f "$FAILFILE"; rm -rf "$STRIP"' EXIT

# Keep one dump per class and format during this invocation. With pipefail, a
# successful grep -q on a long stream could otherwise report the writer's SIGPIPE.
dump_class() {
    local kind="$1" owner="$2" file="$STRIP/$1-$2.txt"
    local flags=()
    case "$kind" in
        signatures) flags=(-s) ;;
        code) flags=(-c) ;;
    esac
    if [ ! -s "$file" ]; then
        javap "${flags[@]}" -p -classpath "$MCJAR" "$owner" > "$file.part" || return 1
        mv "$file.part" "$file" || return 1
    fi
    cat "$file"
}

# ONLY CHECK MIXINS THIS VERSION ACTUALLY APPLIES. The config is per-version now: 1.21.11 drops
# MixinParticleManager (renderParticles is gone — the whole particle render was restructured) and
# WorldRendererAccessor (no entity counter exists any more). Their SOURCE still sits in src/ for the other
# versions, and a checker reading sources instead of the config reports them broken on a version that never
# loads them. That is crying wolf, and a checker nobody believes is worse than none — the same trap as the
# javadoc false positive, one level up.
CFG="versions/$MC/build/resources/main/club.mixins.json"
[ -f "$CFG" ] || CFG="src/main/resources/club.mixins.json"
APPLIED=$(grep -oP '^\s*"\K[A-Za-z0-9_$]+(?=",?\s*$)' "$CFG" 2>/dev/null)
echo "config  : $CFG ($(echo "$APPLIED" | grep -c .) mixins applied)"
echo

for F0 in "$SRC"/*.java; do
    B=$(basename "$F0" .java)
    # Not in this version's config -> not applied -> not our problem here.
    echo "$APPLIED" | grep -qx "$B" || continue

    # STRIP COMMENTS FIRST, and it fixes two bugs with one cut:
    #   1. Javadoc prose. This script's first run "found" a broken getFramerateLimit — in a paragraph
    #      EXPLAINING that getFramerateLimit is gone. An instrument that reads documentation as code is an
    #      instrument that cries wolf, and a checker nobody believes is worse than no checker.
    #   2. Stonecutter's inactive branches, which ARE /* */ comments. Those are the other version's code and
    #      have no business being checked against this one.
    F="$STRIP/$B.java"
    perl -0pe 's{/\*.*?\*/}{}gs; s{//[^\n]*}{}g' "$F0" > "$F"

    # ---- @Mixin(Foo.class) -> the class we are injecting into -------------------------------------
    OWNER_SIMPLE=$(grep -oP '@Mixin\(\s*\K[A-Za-z0-9_]+(?=\.class)' "$F" | head -1)
    [ -n "$OWNER_SIMPLE" ] || continue
    OWNER=$(grep -oP "^import \K[a-z0-9.]+\.$OWNER_SIMPLE(?=;)" "$F" | head -1)
    [ -n "$OWNER" ] || OWNER="net.minecraft.$OWNER_SIMPLE"

    if ! dump_class members "$OWNER" >/dev/null 2>&1; then
        echo "  CLASS GONE   $B  ->  $OWNER"; echo x >> "$FAILFILE"; continue
    fi
    # ---- method = "name(desc)ret" : when a DESCRIPTOR is given, it is part of the selector -------
    # Reading only the name walked straight past club$captureSwing: 1.21.9 swapped that overload's
    # VertexConsumerProvider.Immediate for an OrderedRenderCommandQueue. renderItem still exists — a
    # DIFFERENT overload — so the name resolved and the selector matched nothing. Sixth piece of the
    # signature this script was not reading, sixth launch spent finding out.
    for MD in $(grep -oP 'method\s*=\s*"\K[a-zA-Z0-9_$]+\([^"]*\)[^"]*(?=")' "$F" | sort -u); do
        MN="${MD%%(*}"
        # Compare against javap's own descriptors for that name; if none match, the selector is dead.
        if ! dump_class signatures "$OWNER" 2>/dev/null | grep -A1 "[ .]$MN(" \
             | grep -oP 'descriptor: \K\S+' | grep -qFx "${MD#*(}" 2>/dev/null; then
            # Descriptor comparison is fiddly (javap prints its own form); only shout when NO overload of
            # this name carries the exact parameter list we asked for.
            WANT=$(echo "$MD" | grep -oP '\(\K[^)]*')
            HAVE=$(dump_class signatures "$OWNER" 2>/dev/null | grep -A1 "[ .]$MN(" \
                   | grep -oP 'descriptor: \(\K[^)]*')
            if [ -n "$HAVE" ] && ! echo "$HAVE" | grep -qFx "$WANT"; then
                echo "  BAD OVERLOAD $B  ->  $OWNER::$MN has no overload taking ($WANT) in $MC"
                echo "               (the NAME exists — a different overload — so only the descriptor tells)"
                echo x >> "$FAILFILE"
            fi
        fi
    done

    # ---- method = "name" : the method we inject INTO ----------------------------------------------
    for M in $(grep -oP 'method\s*=\s*"\K[a-zA-Z0-9_$]+' "$F" | sort -u); do
        if ! has_method "$OWNER" "$M"; then
            echo "  NO METHOD    $B  ->  $OWNER :: $M(...)"; echo x >> "$FAILFILE"
            continue
        fi
        # STATIC-NESS. Mixin refuses a non-static handler on a static target and says so only at startup:
        # "non-static callback method ... targets a static method which is not supported". 1.21.4 split
        # ParticleManager.renderParticles into private STATIC workers and that is exactly how it bit us —
        # after this script had already said the name resolved and the call site was there. Names and call
        # sites were never the whole contract; modifiers are part of it.
        TGT_STATIC=$(dump_class members "$OWNER" 2>/dev/null | grep "[ .]$M(" | grep -c 'static')
        TGT_ANY=$(dump_class members "$OWNER" 2>/dev/null | grep -c "[ .]$M(")
        # Only meaningful when every overload agrees; a mixed set needs the descriptor to disambiguate and
        # this check stays quiet rather than guessing (a checker that guesses is a checker nobody believes).
        if [ "${TGT_ANY:-0}" -gt 0 ] && [ "${TGT_STATIC:-0}" = "${TGT_ANY:-0}" ]; then
            HANDLER_STATIC=$(grep -A2 "method\s*=\s*\"$M" "$F" | grep -c 'private static\|public static')
            if [ "${HANDLER_STATIC:-0}" = "0" ] && grep -q "method\s*=\s*\"$M" "$F"; then
                echo "  STATIC MISMATCH  $B  ->  $OWNER::$M is static in $MC; the handler is not"
                echo "                   (mixin rejects this at STARTUP, never at compile time)"
                echo x >> "$FAILFILE"
            fi
        fi
    done

    # ---- @Accessor("field") / @Invoker("method") -------------------------------------------------
    # The script read METHODS and never once looked at a FIELD. @Accessor("regularEntityCount") sailed
    # through every check above and died at startup ("No candidates were found matching
    # regularEntityCount:I") because 1.21.2 renamed the field. javac cannot see it — nothing in Java ties
    # that string to that field — and neither could this, until now.
    for N in $(grep -oP '@(?:Accessor|Invoker)\(\s*"\K[^"]+' "$F" | sort -u); do
        if ! dump_class members "$OWNER" 2>/dev/null | grep -P "[ .]$N\b" >/dev/null; then
            echo "  NO MEMBER    $B  ->  $OWNER :: $N (field or method behind @Accessor/@Invoker)"
            echo x >> "$FAILFILE"
        fi
    done

    # ---- @Inject : the handler's PARAMETERS must be the target's --------------------------------
    # The SEVENTH shape, and the one that cost the owner the 1.21.11 launch before last. 1.21.9 changed
    # renderFirstPersonItem's OWN 9th parameter (VertexConsumerProvider -> OrderedRenderCommandQueue). The
    # name resolved, the @At target resolved, javac was happy — and mixin refused it at startup with
    # "Scanned 0 target(s)", because an @Inject handler is matched against its target's parameter list.
    #
    # Read out of sponge-mixin's own CallbackInjector$Callback.checkDescriptor bytecode, not assumed. It
    # accepts THREE shapes, and two of them would make a naive "handler == target" rule cry wolf:
    #   1. (targetArgs..., CallbackInfo)             — getDescriptor().equals(desc)
    #   2. (CallbackInfo)                            — Target.getSimpleCallbackDescriptor(): args omitted
    #   3. (targetArgs..., CallbackInfo, locals...)  — @Local/LocalCapture, compared per-Type with getSort()
    # So CallbackInfo is the boundary: what precedes it is the target's parameter list, what follows is
    # locals. Shape 2 (nothing before it) is legal and skipped rather than reported.
    #
    # SIMPLE names, not descriptors. The previous attempt at this check resolved every type through the
    # file's imports into a JVM descriptor, and when that resolution failed it printed nothing — a silent
    # pass over the exact bug it was written for. Simple names need no imports and cannot fail that way. A
    # collision (two classes, one simple name) is possible and would under-report; a wrong type almost never
    # keeps its name, and "VertexConsumerProvider" vs "OrderedRenderCommandQueue" is the case that matters.
    perl -0ne '
        while (/\@Inject\s*\(\s*method\s*=\s*"([a-zA-Z0-9_\$]+)[("]/gs) {
            my $target = $1; my $rest = substr($_, pos($_));
            # [\w\$], not \w: in perl, \w excludes the dollar sign, and EVERY handler in this mod is named
            # club$something. The first cut of this check used \w, matched no signature at all, printed
            # nothing, and passed the very bug it was written for — the same silence that got the previous
            # attempt reverted. A checker that cannot fail is worse than no checker.
            next unless $rest =~ /(?:private|public|protected)\s+(?:static\s+)?(<[^>]*>)?[\w\s<>\[\],.\$]*?\s[\w\$]+\s*\(([^)]*)\)/s;
            my ($tparams, $params) = ($1, $2);
            # A handler may be generic: club$cull is declared <E extends BlockEntity> and takes an E. Java
            # erases E to its bound, and mixin only ever sees the erased descriptor — so "E" here IS
            # BlockEntity, and comparing the letter against the class is how this check first cried wolf on
            # 1.21.1, a version that ships and works. Resolve the letters to their bounds instead.
            my %bound;
            if (defined $tparams) {
                for my $tp (split /\s*,\s*/, substr($tparams, 1, -1)) {
                    if ($tp =~ /^\s*(\w+)\s+extends\s+([\w.]+)/) { my ($n,$b)=($1,$2); $b =~ s/.*\.//; $bound{$n}=$b; }
                    elsif ($tp =~ /^\s*(\w+)\s*$/)               { $bound{$1} = "Object"; }
                }
            }
            my @types;
            for my $p (split /\s*,\s*/, $params) {
                $p =~ s/^\s+|\s+$//g; next unless $p;
                my @w = split /\s+/, $p;
                next unless @w >= 2;
                my $t = $w[-2];
                $t =~ s/<.*//; $t =~ s/.*\.//;      # drop generics and package
                $t = $bound{$t} if exists $bound{$t};
                push @types, $t;
            }
            my @before;
            for my $t (@types) { last if $t =~ /^CallbackInfo/; push @before, $t; }
            next unless @before;                     # shape 2: args omitted entirely — legal
            print "$target|" . join(",", @before) . "\n";
        }' "$F" | sort -u | while IFS='|' read -r TGT HTYPES; do
        # Compare against the DESCRIPTOR, not javap's generic signature — because that is what mixin compares
        # (Type.getArgumentTypes over the descriptor, read out of CallbackInjector$Callback.checkDescriptor).
        # The difference is not academic: BlockEntityRenderManager.render is declared render(S state, ...) and
        # javap prints the type VARIABLE "S", which matches no handler and no reality. Descriptors are erased,
        # so S is already BlockEntityRenderState there — and a bare "S" would otherwise read as short. The
        # generic form produced a false alarm on a mixin that demonstrably works on 1.21.11.
        DESCS=$(dump_class signatures "$OWNER" 2>/dev/null | grep -A1 -E "[ .]$TGT\(" \
                | grep -oP 'descriptor: \K\S+')
        [ -n "$DESCS" ] || continue               # target not found by name: other checks own that
        # Any OVERLOAD whose parameters equal the handler's is a match — mixin binds by descriptor, and a
        # name with two overloads is a selector question the BAD OVERLOAD check above already owns.
        MATCH=""
        for D in $DESCS; do
            T=$(printf '%s' "$D" | perl -ne '
                my %P=(B=>"byte",C=>"char",D=>"double",F=>"float",I=>"int",J=>"long",S=>"short",Z=>"boolean");
                s/^\(//; s/\).*$//; my @o;
                while (/\G(\[*)(?:([BCDFIJSZ])|L([^;]+);)/gc) {
                    my ($a,$p,$c)=($1,$2,$3);
                    my $n = defined $p ? $P{$p} : do { my $x=$c; $x =~ s{.*/}{}; $x =~ s/\$/./g; $x };
                    $n .= "[]" x length($a); push @o,$n;
                }
                print join(",",@o);')
            [ "$T" = "$HTYPES" ] && { MATCH=1; break; }
        done
        if [ -z "$MATCH" ]; then
            T1=$(printf '%s' "$(echo "$DESCS" | head -1)" | perl -ne '
                my %P=(B=>"byte",C=>"char",D=>"double",F=>"float",I=>"int",J=>"long",S=>"short",Z=>"boolean");
                s/^\(//; s/\).*$//; my @o;
                while (/\G(\[*)(?:([BCDFIJSZ])|L([^;]+);)/gc) {
                    my ($a,$p,$c)=($1,$2,$3);
                    my $n = defined $p ? $P{$p} : do { my $x=$c; $x =~ s{.*/}{}; $x =~ s/\$/./g; $x };
                    $n .= "[]" x length($a); push @o,$n;
                }
                print join(",",@o);')
            echo "  INJECT ARGS  $B  ->  $OWNER::$TGT parameters differ from the handler's in $MC"
            echo "               target: ($T1)"
            echo "               handler: ($HTYPES)"
            echo "               (mixin says 'Scanned 0 target(s)' at STARTUP; javac cannot see this)"
            echo x >> "$FAILFILE"
        fi
    done

    # ---- @Shadow : the field or method must EXIST in the target ----------------------------------
    # The SIXTH shape, and it cost the owner a launch of 1.21.11 that this script had just called clean.
    # @Shadow is not a string like @Accessor's — the member is named by ordinary Java syntax, so it LOOKS
    # like the compiler is checking it. It is not: the field lives in the target, not in the mixin, and
    # javac only ever sees the declaration. 1.21.11 deleted WorldRenderer.frustum outright (setupFrustum
    # returns the frustum now instead of storing it), and the build stayed green right up to
    # "@Shadow field frustum was not located in the target class net.minecraft.class_761".
    #
    # Matches both shapes: "@Shadow ... name;" (field) and "@Shadow ... name(...)" (method).
    for N in $(perl -0ne 'while (/\@Shadow\b[^;{]*?\s(\w+)\s*[(;]/gs) { print "$1\n" }' "$F" | sort -u); do
        if ! dump_class members "$OWNER" 2>/dev/null | grep -P "[ .]$N\b" >/dev/null; then
            echo "  NO SHADOW    $B  ->  $OWNER :: $N (@Shadow names it, $MC does not have it)"
            echo "               (mixin rejects this at STARTUP; javac never checks a shadowed member)"
            echo x >> "$FAILFILE"
        fi
    done

    # ---- @ModifyReturnValue : the handler's return type must EQUAL the target's ------------------
    # Mixin checks this at startup and nowhere earlier: the handler is bound to its target by NAME, so
    # javac has no idea the two are related. 1.21.2 narrowed GameRenderer.getFov from double to float and
    # our zoom kept returning double — clean build, clean tests, dead client
    # ("Found unexpected return type double, expected float"). Third class of failure this script missed
    # after names and call sites: first modifiers, now types. Same root every time — the contract between
    # handler and target is a whole SIGNATURE, and only part of it was ever being read.
    perl -0ne 'while (/\@ModifyReturnValue\s*\((.*?)\)\s*\n\s*(?:private|public|protected)\s+(?:static\s+)?(\S+)\s+(\w+\$\w+)/gs) {
                   my ($a, $ret, $h) = ($1, $2, $3);
                   my ($m) = $a =~ /method\s*=\s*"([a-zA-Z0-9_\$]+)/;
                   print "$m\t$ret\t$h\n" if $m;
               }' "$F" | sort -u |
    while IFS=$'\t' read -r M RET H; do
        # javap prints the declared return type in the signature line.
        TRET=$(dump_class members "$OWNER" 2>/dev/null | grep -m1 "[ .]$M(" \
               | sed 's/^ *//; s/^\(public\|private|protected\|static\| \)*//' | awk '{for(i=1;i<=NF;i++) if($i ~ /'"$M"'\(/) {print $(i-1); exit}}')
        # Compare only the simple name — javap prints fully-qualified types, the source may import them.
        # Strip generics from BOTH sides FIRST. javap prints the target's declared signature, so a generic
        # return comes back fully parameterised: java.util.Optional<net.minecraft.item.tooltip.TooltipData>.
        # Taking ##*. before stripping <...> grabbed the text after the last dot — which sits INSIDE the
        # generic — and yielded "TooltipData>", false-alarming against a handler returning Optional. Mixin
        # compares the ERASED descriptor (Ljava/util/Optional;), where the parameter is gone on both sides;
        # the check must erase it too. (Fourth false positive this file has cost — see the type-variable note.)
        TRET="${TRET%%<*}"; RET="${RET%%<*}"
        TSHORT="${TRET##*.}"; RSHORT="${RET##*.}"
        # A TYPE VARIABLE (T, E, ...) erases to Object, and a handler returning Object is then correct.
        # Without this the script called MixinSimpleOption broken on the SHIPPING 1.21.1 build — the third
        # false positive calibration has caught, and the reason 1.21.1 is run first every single time.
        if echo "$TSHORT" | grep -qE '^[A-Z][0-9]?$'; then continue; fi
        if [ -n "$TSHORT" ] && [ -n "$RSHORT" ] && [ "$TSHORT" != "$RSHORT" ]; then
            echo "  RETURN TYPE  $B  ->  $H returns $RSHORT; $OWNER::$M returns $TSHORT in $MC"
            echo "               (@ModifyReturnValue must match exactly — mixin rejects this at STARTUP)"
            echo x >> "$FAILFILE"
        fi
    done

    # ---- @At(target = "Lowner;name(desc)ret") : the call we inject AT -----------------------------
    # [A-Za-z...] — a NAMED class path has capitals in it (ClientPlayerEntity). A lowercase-only class made
    # every target silently unmatchable, and the script reported "all clear" over a file it never parsed.
    for T in $(grep -oP 'L[A-Za-z0-9/$_]+;[A-Za-z0-9_$]+\([^)]*\)[A-Za-z\[][A-Za-z0-9/$_;]*' "$F" | sort -u); do
        TOWNER="${T%%;*}"; TOWNER="${TOWNER#L}"; TOWNER="${TOWNER//\//.}"
        TNAME="${T#*;}"; TNAME="${TNAME%%(*}"
        if ! dump_class members "$TOWNER" >/dev/null 2>&1; then
            echo "  TARGET CLASS GONE  $B  ->  $TOWNER"; echo x >> "$FAILFILE"; continue
        fi
        if ! has_method "$TOWNER" "$TNAME"; then
            echo "  NO TARGET    $B  ->  $TOWNER :: $TNAME(...)"; echo x >> "$FAILFILE"
        fi
    done

    # ---- THE ONE THAT ACTUALLY BIT US ------------------------------------------------------------
    # (method = M, at = @At(INVOKE, target = T)) means: T is CALLED INSIDE M. Both can exist and the
    # injection still fail — that is exactly what happened to club$noSwapDipOnDamage, where 1.21.4 moved
    # the areEqual call out of updateHeldItems into a new helper. Names all resolved; the pair did not.
    # So pair them up and read M's real bytecode.
    # Capture from the annotation up to the method it decorates. NOT /\((.*?)\)/ — an @At target is itself
    # a descriptor full of parentheses, so a lazy match to the first ")" stops inside the target string and
    # finds nothing. This whole check sat silent and green for exactly that reason until it was asked
    # whether it saw ANY input at all. A check that cannot fail is not a check.
    perl -0ne 'while (/\@(?:Inject|WrapOperation|ModifyExpressionValue|Redirect|ModifyArgs?|ModifyVariable)\b(.*?)(?=\n\s*(?:private|public|protected)\s)/gs) {
                   my $a = $1;
                   my ($m) = $a =~ /method\s*=\s*"([a-zA-Z0-9_\$]+)/;
                   my ($t) = $a =~ /target\s*=\s*"L[A-Za-z0-9\/\$_]+;([A-Za-z0-9_\$]+)\(/;
                   print "$m\t$t\n" if $m && $t;
               }' "$F" | sort -u |
    while IFS=$'\t' read -r M T; do
        BODY=$(dump_class code "$OWNER" 2>/dev/null | awk -v m="$M" '
            $0 ~ "[ .]"m"\\(" {f=1}
            f && /^  [a-zA-Z]/ && $0 !~ "[ .]"m"\\(" {f=0}
            f')
        if [ -n "$BODY" ] && ! grep -qF -e ".$T:" -e "Method $T:" <<< "$BODY"; then
            echo "  NOT CALLED   $B  ->  $T is not invoked inside $OWNER::$M in $MC"
            echo "               (the name exists; the CALL SITE moved or went — this is the one that"
            echo "                fails at startup with 'Scanned 0 target(s)' and a green build)"
            echo x >> "$FAILFILE"
        fi
    done
done

echo
if [ -s "$FAILFILE" ]; then
    echo "$(wc -l < "$FAILFILE") broken target(s) above. Fix them before asking anyone to launch."
    exit 1
fi
echo "every @Mixin class, method= and @At target resolves against $MC."
echo "Remember what this does NOT prove: that each INVOKE still occurs inside its enclosing method."

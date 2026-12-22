"""The scores taken from the Mutopia Project: what they are called and how they want to be played.

id | Mutopia path[:file] | title | Turkish title | composer | level | pace | style | hands
pace  multiplies the tempo of the file, which often holds none at all
style r = romantic: pedal and rubato, c = classical: light pedal, d = dry and steady
hands lists the tracks for right and left when there are more than two (R1,2 L3)
"""
PIECES = '''
clair_de_lune|DebussyC/L75/debussy_Ste_Bergamesq_Clair|Clair de Lune|Ay Işığı (Clair de Lune)|Claude Debussy|4|1.1|r
arabesque_1|DebussyC/L66/debussy_Arabesque_1|Arabesque No. 1|Arabesk No. 1|Claude Debussy|4|.78|r
gymnopedie_1_full|SatieE/gymnopedie_1|Gymnopédie No. 1 (complete)|Gymnopédie No. 1 (tamamı)|Erik Satie|3|.78|r
gymnopedie_3|SatieE/gymnopedie_3|Gymnopédie No. 3|Gymnopédie No. 3|Erik Satie|2|1.05|r
gnossienne_1|SatieE/Gnossienne/no_1|Gnossienne No. 1|Gnossienne No. 1|Erik Satie|3|1|r
gnossienne_3|SatieE/Gnossienne/no_3|Gnossienne No. 3|Gnossienne No. 3|Erik Satie|3|1.7|r
nocturne_9_2|ChopinFF/O9/chopin_nocturne_op9_n2|Nocturne in E-flat, Op. 9 No. 2|Noktürn Mi bemol, Op. 9 No. 2|Frédéric Chopin|4|.78|r
nocturne_9_1|ChopinFF/O9/nocturne_in_b-flat_minor|Nocturne in B-flat minor, Op. 9 No. 1|Noktürn Si bemol minör, Op. 9 No. 1|Frédéric Chopin|4|.86|r
nocturne_27_2|ChopinFF/O27/chopin-nocturne-8|Nocturne in D-flat, Op. 27 No. 2|Noktürn Re bemol, Op. 27 No. 2|Frédéric Chopin|5|.85|r
nocturne_72_1|ChopinFF/O72/nocturne_in_e_minor|Nocturne in E minor, Op. 72 No. 1|Noktürn Mi minör, Op. 72 No. 1|Frédéric Chopin|4|.82|r
minute_waltz|ChopinFF/O64/chopin_valse_op64_no1|Minute Waltz|Dakika Valsi|Frédéric Chopin|4|.88|c
waltz_69_2|ChopinFF/O69/w10-h-moll-cfi|Waltz in B minor, Op. 69 No. 2|Vals Si minör, Op. 69 No. 2|Frédéric Chopin|4|.9|r
fantaisie_impromptu|ChopinFF/O66/chopin_fantaisie-impromptu|Fantaisie-Impromptu|Fantezi-Emprompti|Frédéric Chopin|5|.95|r
prelude_28_4|ChopinFF/O28/Chop-28-4|Prelude in E minor, Op. 28 No. 4|Prelüd Mi minör, Op. 28 No. 4|Frédéric Chopin|3|.95|r
prelude_28_6|ChopinFF/O28/Chop-28-6|Prelude in B minor, Op. 28 No. 6|Prelüd Si minör, Op. 28 No. 6|Frédéric Chopin|3|.95|r
prelude_28_7|ChopinFF/O28/Chop-28-7|Prelude in A major, Op. 28 No. 7|Prelüd La majör, Op. 28 No. 7|Frédéric Chopin|2|.62|r
raindrop|ChopinFF/O28/Chop-28-15|Raindrop Prelude|Yağmur Damlası Prelüdü|Frédéric Chopin|4|.95|r
prelude_28_20|ChopinFF/O28/Chop-28-20|Prelude in C minor, Op. 28 No. 20|Prelüd Do minör, Op. 28 No. 20|Frédéric Chopin|3|.9|r
revolutionary|ChopinFF/O10/op-10-12-wfi|Revolutionary Étude|Devrim Etüdü|Frédéric Chopin|5|.82|r
black_keys|ChopinFF/O10/chp-10-05|Black Key Étude|Siyah Tuşlar Etüdü|Frédéric Chopin|5|.92|c
aeolian_harp|ChopinFF/O25/chopin-op-25-01|Aeolian Harp Étude|Rüzgâr Arpı Etüdü|Frédéric Chopin|5|.85|r
ballade_1|ChopinFF/O23/chopin-op23-ballade-1|Ballade No. 1 in G minor|Balad No. 1 Sol minör|Frédéric Chopin|5|1.25|r
fur_elise_full|BeethovenLv/WoO59/fur_Elise_WoO59|Für Elise (complete)|Für Elise (tamamı)|Ludwig van Beethoven|3|.8|c
moonlight_1_full|BeethovenLv/O27/moonlight:moonlight1|Moonlight Sonata, 1st movement (complete)|Ay Işığı Sonatı, 1. bölüm (tamamı)|Ludwig van Beethoven|3|.9|r
moonlight_3|BeethovenLv/O27/moonlight:moonlight3|Moonlight Sonata, 3rd movement|Ay Işığı Sonatı, 3. bölüm|Ludwig van Beethoven|5|2.45|c
pathetique_2|BeethovenLv/O13/pathetique-2|Pathétique Sonata, 2nd movement|Patetik Sonat, 2. bölüm|Ludwig van Beethoven|4|.88|r
pathetique_3|BeethovenLv/O13/pathetique-3|Pathétique Sonata, Rondo|Patetik Sonat, Rondo|Ludwig van Beethoven|5|.92|c
symphony_5|BeethovenLv/O67/beethoven_fifth_op67|Symphony No. 5, 1st movement|5. Senfoni, 1. bölüm|Ludwig van Beethoven|5|.92|c
lost_penny|BeethovenLv/O129/beethoven_rondo_op129|Rage Over a Lost Penny|Kayıp Kuruşun Öfkesi|Ludwig van Beethoven|5|1|d
rondo_alla_turca|MozartWA/KV331/KV331_3_RondoAllaTurca|Rondo alla Turca (complete)|Türk Marşı (tamamı)|Wolfgang Amadeus Mozart|4|1.25|d
sonata_k331|MozartWA/KV331/KV331_1_1_tema|Sonata in A, K. 331 (theme)|La majör Sonat, K. 331 (tema)|Wolfgang Amadeus Mozart|3|1|c
sonata_facile|MozartWA/KV545/K545-1|Sonata Facile, K. 545, 1st movement|Kolay Sonat, K. 545, 1. bölüm|Wolfgang Amadeus Mozart|3|1|c
sonata_facile_3|MozartWA/KV545/K545-3|Sonata Facile, K. 545, Rondo|Kolay Sonat, K. 545, Rondo|Wolfgang Amadeus Mozart|3|1|c
kleine_nachtmusik|MozartWA/KV525/eine-kleine-nachtmusik-mvt1|Eine kleine Nachtmusik|Küçük Bir Gece Müziği|Wolfgang Amadeus Mozart|4|.98|d|R1,2 L3,4
invention_1|BachJS/BWV772/bach-invention-01|Invention No. 1 in C|Envansiyon No. 1 Do majör|Johann Sebastian Bach|3|.88|d
invention_4|BachJS/BWV775/bach-invention-04|Invention No. 4 in D minor|Envansiyon No. 4 Re minör|Johann Sebastian Bach|3|.95|d
invention_8|BachJS/BWV779/bach-invention-08|Invention No. 8 in F|Envansiyon No. 8 Fa majör|Johann Sebastian Bach|3|1.05|d
invention_13|BachJS/BWV784/bach-invention-13|Invention No. 13 in A minor|Envansiyon No. 13 La minör|Johann Sebastian Bach|3|.8|d
toccata_fugue|BachJS/BWV565/ToccataFugue|Toccata and Fugue in D minor|Tokata ve Füg Re minör|Johann Sebastian Bach|5|1.1|c|R1 L2,3
prelude_c_minor|BachJS/BWV847/bwv847a|Prelude in C minor, BWV 847|Prelüd Do minör, BWV 847|Johann Sebastian Bach|4|.9|d
goldberg_aria|BachJS/BWV988/bwv-988-aria|Goldberg Variations: Aria|Goldberg Varyasyonları: Arya|Johann Sebastian Bach|3|.8|c
minuet_g_minor|BachJS/BWVAnh115/anna-magdalena-05|Minuet in G minor|Menuet Sol minör|Christian Petzold|2|.85|c
musette|BachJS/BWVAnh126/anna-magdalena-22|Musette in D|Müzet Re majör|Johann Sebastian Bach|2|.75|d
air_g_string|BachJS/BWV1068/bach-air:bach-air-score|Air on the G String|Sol Teli Üzerine Hava|Johann Sebastian Bach|3|1|r|R1,2 L3,4
maple_leaf_rag|JoplinS/maple|Maple Leaf Rag|Maple Leaf Rag|Scott Joplin|4|.82|d
entertainer_full|JoplinS/entertainer|The Entertainer (complete)|The Entertainer (tamamı)|Scott Joplin|4|1.05|d
pineapple_rag|JoplinS/PineappleRag|Pineapple Rag|Pineapple Rag|Scott Joplin|4|.95|d
elite_syncopations|JoplinS/EliteSyncopations|Elite Syncopations|Elite Syncopations|Scott Joplin|4|1.4|d
bethena|JoplinS/bethena|Bethena|Bethena|Scott Joplin|4|.9|c
solace|JoplinS/solace|Solace|Solace|Scott Joplin|4|.95|c
traumerei|SchumannR/O15/SchumannOp15No07|Träumerei|Düş (Träumerei)|Robert Schumann|3|.85|r
foreign_lands|SchumannR/O15/SchumannOp15No01|Of Foreign Lands and Peoples|Yabancı Ülkeler ve İnsanlar|Robert Schumann|2|.85|r
wild_horseman|SchumannR/O68/schumann-op68-08-cavalier-sauvage|The Wild Horseman|Vahşi Süvari|Robert Schumann|2|.95|d
happy_farmer|SchumannR/O68/schumann-op68-10-gai-laboureur|The Happy Farmer|Neşeli Çiftçi|Robert Schumann|2|1.05|c
death_of_ase|GriegE/O46/02-lamortdase|Peer Gynt: The Death of Åse|Peer Gynt: Åse'nin Ölümü|Edvard Grieg|3|1|r|*
anitras_dance|GriegE/O46/03-anitrasdance:anitrasdance|Peer Gynt: Anitra's Dance|Peer Gynt: Anitra'nın Dansı|Edvard Grieg|4|1|d|R1,2 L5,7
mountain_king_full|GriegE/O46/Dans_l_antre_du_roi_de_la_montagne|In the Hall of the Mountain King (complete)|Dağ Kralının Sarayında (tamamı)|Edvard Grieg|4|1|d
wedding_troldhaugen|GriegE/O65/troldhaugen|Wedding Day at Troldhaugen|Troldhaugen'de Düğün Günü|Edvard Grieg|5|1|c
march_of_trolls|GriegE/O54/Troldtog|March of the Trolls|Trollerin Marşı|Edvard Grieg|5|1|d
consolation_3|LisztF/S.172/liszt-consolation-no3|Consolation No. 3|Teselli No. 3|Franz Liszt|4|.95|r
rach_c_sharp|RachmaninoffS/O3/rach-prelude-op3-no2|Prelude in C-sharp minor|Prelüd Do diyez minör|Sergei Rachmaninoff|5|.75|r|*
rach_g_minor|RachmaninoffS/O23/rach-prelude23-05|Prelude in G minor, Op. 23 No. 5|Prelüd Sol minör, Op. 23 No. 5|Sergei Rachmaninoff|5|1|c
promenade|MussorgskyM/pictures-at-an-exhibition:promenade-1|Pictures at an Exhibition: Promenade|Bir Sergiden Tablolar: Promenad|Modest Mussorgsky|3|1.1|c
great_gate|MussorgskyM/pictures-at-an-exhibition:great-gate|The Great Gate of Kiev|Kiev'in Büyük Kapısı|Modest Mussorgsky|5|1.05|r|*
old_french_song|TchaikovskyPI/O39/16OldFrenchSong|Old French Song|Eski Fransız Şarkısı|Pyotr Tchaikovsky|2|.95|c
wooden_soldiers|TchaikovskyPI/O39/05MarchOfTheWoodenSoldiers|March of the Wooden Soldiers|Tahta Askerlerin Marşı|Pyotr Tchaikovsky|2|.95|d
brahms_waltz|BrahmsJ/O39/waltz-op39-15|Waltz in A-flat, Op. 39 No. 15|Vals La bemol, Op. 39 No. 15|Johannes Brahms|3|.9|r
brahms_intermezzo|BrahmsJ/O118/intermezzo|Intermezzo in A, Op. 118 No. 2|Entermezzo La majör, Op. 118 No. 2|Johannes Brahms|5|.85|r
moment_musical_3|SchubertF/D780/MomentsNo3|Moment Musical No. 3|Müzikal An No. 3|Franz Schubert|3|1.05|d
impromptu_2|SchubertF/D899/SchubertF-D899-2-Impromptu|Impromptu in E-flat, Op. 90 No. 2|Emprompti Mi bemol, Op. 90 No. 2|Franz Schubert|5|1.1|c
impromptu_3|SchubertF/D899/SchubertF-D899-3-Impromptu|Impromptu in G-flat, Op. 90 No. 3|Emprompti Sol bemol, Op. 90 No. 3|Franz Schubert|5|1|r|*
spanish_romance|Anonymous/spanish-romance|Spanish Romance|İspanyol Romansı|Traditional, Spain|2|.92|r|1
berceuse_dolly|FaureG/O56/faure_dolly_berceuse|Berceuse from Dolly|Dolly'den Ninni|Gabriel Fauré|3|1|r
stars_and_stripes|SousaJP/TheStarsAndStripesForever|The Stars and Stripes Forever|Yıldızlar ve Çizgiler Marşı|John Philip Sousa|4|1|d
liberty_bell|SousaJP/TheLibertyBell|The Liberty Bell March|Özgürlük Çanı Marşı|John Philip Sousa|4|1|d
wedding_march|Mendelssohn-BartholdyF/O61/Sommernachtstraum-wedding-march|Wedding March|Düğün Marşı|Felix Mendelssohn|4|1.05|c|R1 L2,3
gondola_song|Mendelssohn-BartholdyF/O19/Lieder-ohne-Worte-Venetianisches-Gondellied-Op19-No6|Venetian Gondola Song|Venedik Gondol Şarkısı|Felix Mendelssohn|3|1|r
burgmuller_arabesque|BurgmullerJFF/O100/25EF-02|Arabesque, Op. 100 No. 2|Arabesk, Op. 100 No. 2|Friedrich Burgmüller|2|.85|d
burgmuller_ballade|BurgmullerJFF/O100/25EF-15|Ballade, Op. 100 No. 15|Balad, Op. 100 No. 15|Friedrich Burgmüller|3|1|d
clementi_sonatina|ClementiM/O36/sonatina-1:sonatina-1|Sonatina in C, Op. 36 No. 1|Sonatin Do majör, Op. 36 No. 1|Muzio Clementi|2|.95|d
carmen_prelude|BizetG/prelude|Carmen: Prelude (Toreador)|Carmen: Prelüd (Toreador)|Georges Bizet|4|1|d
la_traviata|VerdiG/Traviata_02|La Traviata: Drinking Song|La Traviata: İçki Şarkısı|Giuseppe Verdi|4|1.6|d
blue_danube|StraussJJ/O314/blue_danube|The Blue Danube|Mavi Tuna|Johann Strauss II|2|1|c
scriabin_etude|ScriabinA/O2/scriabin_etude_2_1|Étude in C-sharp minor, Op. 2 No. 1|Etüt Do diyez minör, Op. 2 No. 1|Alexander Scriabin|4|.82|r
first_noel|Traditional/first_noel|The First Noel|İlk Noel|Traditional, England|2|1.35|c
vivaldi_spring|VivaldiA/O8/spring:spring-score|The Four Seasons: Spring|Dört Mevsim: İlkbahar|Antonio Vivaldi|4|.9|d|R1,2 L4,5
vivaldi_winter|VivaldiA/O8/winter:winter-score-1|The Four Seasons: Winter (Largo)|Dört Mevsim: Kış (Largo)|Antonio Vivaldi|3|1|c|R1,2 L4,5
'''


def pieces():
    for line in PIECES.strip().splitlines():
        f = line.split('|')
        yield dict(id=f[0], path=f[1].split(':')[0], file=(f[1].split(':') + [None])[1], title=f[2],
                   title_tr=f[3], composer=f[4], level=int(f[5]), pace=float(f[6]), style=f[7],
                   hands=f[8] if len(f) > 8 else None)

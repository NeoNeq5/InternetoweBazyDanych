\NeedsTeXFormat{LaTeX2e}
\ProvidesClass{pwrdoc}[2025/07/13 PWr Document Class]

\LoadClass[a4paper,12pt]{article}

% Required packages
\RequirePackage[utf8]{inputenc}
\RequirePackage[T1]{fontenc}
\RequirePackage{graphicx}
\RequirePackage{float}
\RequirePackage{geometry}
\RequirePackage{ifthen}
\RequirePackage{lmodern}

% Page geometry
\geometry{margin=2.5cm}

% User metadata commands
\newcommand{\course}[1]{\def\@course{#1}}
\newcommand{\authorA}[1]{\def\@authorA{#1}}
\newcommand{\indexA}[1]{\def\@indexA{#1}}
\newcommand{\authorB}[1]{\def\@authorB{#1}}
\newcommand{\indexB}[1]{\def\@indexB{#1}}
\newcommand{\authorC}[1]{\def\@authorC{#1}}
\newcommand{\indexC}[1]{\def\@indexC{#1}}
\newcommand{\instructor}[1]{\def\@instructor{#1}}
\newcommand{\reportyear}[1]{\def\@year{#1}}

% Default values
\title{}
\course{Nazwa kursu}
\authorA{}
\indexA{}
\authorB{}
\indexB{}
\authorC{}
\indexC{}
\instructor{Dr hab. inż. Imię Nazwisko, prof. PWr}
\reportyear{2025}

% Title page command with inline authors and dynamic spacing
\newcommand{\pwrtitlepage}{
    \thispagestyle{empty}
    
    \begin{figure}[H]
    \centering
    \includegraphics[width=0.25\linewidth]{pwr-logo.png}
    \end{figure}
    
    \vspace{2ex}
    
    \begin{center}
    {\Large\textbf{\@course}}\\[1ex]
    {\large\textit{Projekt}}\\[6ex]
    \end{center}

    \vspace{4ex}
    \noindent\makebox[\textwidth][c]{\rule{\textwidth}{0.4pt}}
    
    \vspace{1ex}
    {\centering\Huge\bfseries \@title\par}
    \vspace{1ex}
    
    \noindent\makebox[\textwidth][c]{\rule{\textwidth}{0.4pt}}

    \vspace{2ex}

    % Inline authors with dynamic vertical spacing
    \newcounter{authorcount}
    \setcounter{authorcount}{0}
    \ifthenelse{\not\equal{\@authorA}{}}{\addtocounter{authorcount}{1}}{}
    \ifthenelse{\not\equal{\@authorB}{}}{\addtocounter{authorcount}{1}}{}
    \ifthenelse{\not\equal{\@authorC}{}}{\addtocounter{authorcount}{1}}{}
    
    \ifthenelse{\value{authorcount}=1}{\vspace*{12ex}}{}
    \ifthenelse{\value{authorcount}=2}{\vspace*{8ex}}{}
    \ifthenelse{\value{authorcount}=3}{\vspace*{4ex}}{}
    
    \begin{center}
        \begin{tabular}{c}
            \ifthenelse{\equal{\@authorA}{}}{}{%
            {\Large\textbf{\@authorA}} \\[0.5ex]
            \textsl{nr indeksu: \@indexA} \\[4ex]
            }
            \ifthenelse{\equal{\@authorB}{}}{}{%
            {\Large\textbf{\@authorB}} \\[0.5ex]
            \textsl{nr indeksu: \@indexB} \\[4ex]
            }
            \ifthenelse{\equal{\@authorC}{}}{}{%
            {\Large\textbf{\@authorC}} \\[0.5ex]
            \textsl{nr indeksu: \@indexC}
            }
        \end{tabular}
    \end{center}
    
    \vspace{3ex}
    \vfill
    
    \begin{center}
    \begin{minipage}[c]{0.5\textwidth}
      \centering
      \textbf{Prowadzący:}\\[1ex]
      \@instructor
    \end{minipage}
    \end{center}
    
    \vspace{6ex}
    
    \begin{center}
    {\large\textbf{Wrocław, \@year}}
    \end{center}
    
    \newpage
    \tableofcontents
    \newpage
}

\endinput
